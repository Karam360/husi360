//go:build android

package libcore

import (
	"net/netip"

	"github.com/sagernet/sing-box/log"
	E "github.com/sagernet/sing/common/exceptions"
	"github.com/sagernet/sing/service"

	"github.com/xchacha20-poly1305/husi/libcore/v2/hotspot"
	"github.com/xchacha20-poly1305/husi/libcore/v2/oscall"
)

// AttachHotspot forwards the devices tethered behind the TUN device through the running instance,
// until DetachHotspot or until that instance stops. The caller keeps fileDescriptor, so the same
// device can be attached again to the next instance.
func (s *Service) AttachHotspot(fileDescriptor int32, mtu int32, addresses []string, dnsServers []string) error {
	options := hotspot.Options{MTU: uint32(mtu)}
	for _, address := range addresses {
		prefix, err := netip.ParsePrefix(address)
		if err != nil {
			return E.Cause(err, "parse hotspot address")
		}
		options.Address = append(options.Address, prefix)
	}
	for _, dnsServer := range dnsServers {
		address, err := netip.ParseAddr(dnsServer)
		if err != nil {
			return E.Cause(err, "parse hotspot DNS server")
		}
		options.DNSAddress = append(options.DNSAddress, address)
	}

	s.access.Lock()
	defer s.access.Unlock()
	s.detachHotspotLocked()
	if s.host == nil {
		return E.New("service not started")
	}
	instance := s.host.Started().Instance()
	if instance == nil || instance.Box() == nil {
		return E.New("no running instance to attach the hotspot to")
	}
	ctx := instance.Context()
	options.Router = instance.Box().Router()
	options.NetworkManager = instance.Box().Network()
	options.Logger = service.FromContext[log.Factory](ctx).NewLogger("inbound/tun[" + hotspot.InboundTag + "]")

	ownDescriptor, err := oscall.Dup(int(fileDescriptor))
	if err != nil {
		return E.Cause(err, "duplicate the hotspot TUN descriptor")
	}
	share, err := hotspot.Attach(ctx, ownDescriptor, options)
	if err != nil {
		return err
	}
	s.hotspotShare = share
	return nil
}

func (s *Service) DetachHotspot() {
	s.access.Lock()
	defer s.access.Unlock()
	s.detachHotspotLocked()
}
