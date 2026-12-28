// Package hotspot carries the traffic of devices tethered to this phone through a running
// sing-box instance.
//
// Android's tethering routes those devices into a TUN device that belongs to a test network (see
// fr.husi.bg.hotspot on the Kotlin side). Their packets enter the core here, next to the VPN's own
// TUN inbound, so they never depend on which apps the VPN covers.
package hotspot

import (
	"context"
	"net"
	"net/netip"
	"os"
	"slices"

	"github.com/sagernet/sing-box/adapter"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-tun"
	"github.com/sagernet/sing-tun/gtcpip/header"
	"github.com/sagernet/sing/common/control"
	E "github.com/sagernet/sing/common/exceptions"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/common/x/list"
)

// InboundTag names tethered traffic in logs, in the connection list and to route rules.
const InboundTag = "hotspot-in"

const unknownUserID = -1

type Options struct {
	Router         adapter.Router
	NetworkManager adapter.NetworkManager
	Logger         log.ContextLogger
	// MTU, Address and DNSAddress describe the TUN device; Android has configured it already.
	MTU     uint32
	Address []netip.Prefix
	// DNSAddress are the servers tethering forwards DNS queries to. They exist only as
	// addresses: every query sent to them is answered by the instance's own DNS.
	DNSAddress []netip.Addr
}

// Share is one TUN device attached to one instance.
type Share struct {
	ctx            context.Context
	options        Options
	device         tun.Tun
	stack          tun.Stack
	updateCallback *list.Element[tun.DefaultInterfaceUpdateCallback]
}

var _ tun.Handler = (*Share)(nil)

// Attach starts reading the TUN device behind fileDescriptor. The descriptor belongs to the Share
// from here on, and is closed when Attach fails.
func Attach(ctx context.Context, fileDescriptor int, options Options) (*Share, error) {
	device, err := tun.New(options.tunOptions(fileDescriptor))
	if err != nil {
		_ = os.NewFile(uintptr(fileDescriptor), "tun").Close()
		return nil, E.Cause(err, "open the hotspot TUN device")
	}
	return attachDevice(ctx, device, options)
}

func (o Options) tunOptions(fileDescriptor int) tun.Options {
	options := tun.Options{
		FileDescriptor: fileDescriptor,
		MTU:            o.MTU,
		DNSMode:        tun.DNSModeHijack,
		DNSAddress:     o.DNSAddress,
		Logger:         o.Logger,
	}
	for _, prefix := range o.Address {
		if prefix.Addr().Is4() {
			options.Inet4Address = append(options.Inet4Address, prefix)
		} else {
			options.Inet6Address = append(options.Inet6Address, prefix)
		}
	}
	return options
}

func attachDevice(ctx context.Context, device tun.Tun, options Options) (*Share, error) {
	share := &Share{ctx: ctx, options: options, device: device}
	const defaultStack = ""
	stack, err := tun.NewStack(defaultStack, tun.StackOptions{
		Context:         ctx,
		Tun:             device,
		TunOptions:      options.tunOptions(0),
		UDPTimeout:      C.UDPTimeout,
		ICMPTimeout:     C.ICMPTimeout,
		Handler:         share,
		Logger:          options.Logger,
		InterfaceFinder: options.NetworkManager.InterfaceFinder(),
	})
	if err != nil {
		return nil, E.Errors(E.Cause(err, "create the hotspot stack"), device.Close())
	}
	err = stack.Start()
	if err != nil {
		return nil, E.Errors(E.Cause(err, "start the hotspot stack"), stack.Close(), device.Close())
	}
	share.stack = stack
	// The instance resets its own inbounds when the phone moves to another network. This one was
	// added afterwards, so it has to listen for itself.
	monitor := options.NetworkManager.InterfaceMonitor()
	if monitor != nil {
		share.updateCallback = monitor.RegisterCallback(func(*control.Interface, int) {
			stack.ResetNetwork()
		})
	}
	return share, nil
}

// Close stops forwarding. Tethered devices lose their connection until another Share takes over
// the TUN device; they are never let out another way.
func (s *Share) Close() error {
	if s.updateCallback != nil {
		s.options.NetworkManager.InterfaceMonitor().UnregisterCallback(s.updateCallback)
	}
	return E.Errors(s.stack.Close(), s.device.Close())
}

func (s *Share) metadata(source M.Socksaddr, destination M.Socksaddr) adapter.InboundContext {
	return adapter.InboundContext{
		Inbound:     InboundTag,
		InboundType: C.TypeTun,
		Source:      source,
		Destination: destination,
		// Android hides the devices behind the phone's own address on this TUN, so looking up
		// the app that owns a connection could only fail, once per connection.
		ProcessInfo: &adapter.ConnectionOwner{UserId: unknownUserID},
	}
}

func (s *Share) isDNSServer(address netip.Addr) bool {
	return slices.Contains(s.options.DNSAddress, address)
}

func (s *Share) JudgeFlow(network uint8, source netip.AddrPort, destination netip.AddrPort, firstPacket []byte) tun.FlowVerdict {
	if s.isDNSServer(destination.Addr()) {
		if network == uint8(header.UDPProtocolNumber) {
			return tun.FlowVerdict{Action: tun.ActionHijackDNS}
		}
		return tun.FlowVerdict{Action: tun.ActionAccept}
	}
	return adapter.JudgeFlow(s.options.Router, s.metadata(M.Socksaddr{}, M.Socksaddr{}), network, source, destination, firstPacket)
}

func (s *Share) NewDNSPacket(payload []byte, source M.Socksaddr, destination M.Socksaddr, writer N.PacketWriter) {
	ctx := log.ContextWithNewID(s.ctx)
	metadata := s.metadata(source, destination)
	metadata.Network = N.NetworkUDP
	metadata.Protocol = C.ProtocolDNS
	s.options.Logger.InfoContext(ctx, "inbound DNS packet from ", source)
	s.options.Router.HijackDNSPacket(ctx, payload, writer, metadata)
}

func (s *Share) NewConnectionEx(ctx context.Context, conn net.Conn, source M.Socksaddr, destination M.Socksaddr, onClose N.CloseHandlerFunc) {
	ctx = log.ContextWithNewID(ctx)
	metadata := s.metadata(source, destination)
	if s.isDNSServer(destination.Addr) {
		metadata.Protocol = C.ProtocolDNS
	}
	s.options.Logger.InfoContext(ctx, "inbound connection from ", source, " to ", destination)
	s.options.Router.RouteConnectionEx(ctx, conn, metadata, onClose)
}

func (s *Share) NewPacketConnectionEx(ctx context.Context, conn N.PacketConn, source M.Socksaddr, destination M.Socksaddr, onClose N.CloseHandlerFunc) {
	ctx = log.ContextWithNewID(ctx)
	metadata := s.metadata(source, destination)
	if s.isDNSServer(destination.Addr) {
		metadata.Protocol = C.ProtocolDNS
	}
	s.options.Logger.InfoContext(ctx, "inbound packet connection from ", source, " to ", destination)
	s.options.Router.RoutePacketConnectionEx(ctx, conn, metadata, onClose)
}
