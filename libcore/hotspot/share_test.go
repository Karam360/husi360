package hotspot

import (
	"context"
	"net"
	"net/netip"
	"testing"
	"time"

	"github.com/sagernet/sing-box/adapter"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-tun"
	"github.com/sagernet/sing/common/buf"
	"github.com/sagernet/sing/common/control"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/common/x/list"

	"github.com/stretchr/testify/assert"
	"github.com/stretchr/testify/require"
)

const testMTU = 1500

var (
	phoneAddress = netip.MustParsePrefix("192.0.2.2/24")
	dnsServer    = netip.MustParseAddr("192.0.2.1")
	website      = netip.MustParseAddrPort("198.51.100.7:443")
)

// fakeRouter stands in for the instance and records what tethered traffic looks like to it.
type fakeRouter struct {
	adapter.Router
	connections chan adapter.InboundContext
	dnsQueries  chan adapter.InboundContext
}

func newFakeRouter() *fakeRouter {
	return &fakeRouter{
		connections: make(chan adapter.InboundContext, 1),
		dnsQueries:  make(chan adapter.InboundContext, 1),
	}
}

func (r *fakeRouter) PreMatch(adapter.InboundContext, []byte) adapter.PreMatchResult {
	return adapter.PreMatchResult{Action: adapter.PreMatchContinue}
}

func (r *fakeRouter) RouteConnectionEx(_ context.Context, conn net.Conn, metadata adapter.InboundContext, _ N.CloseHandlerFunc) {
	r.connections <- metadata
	greeting := make([]byte, len("ping"))
	_, err := conn.Read(greeting)
	if err != nil {
		return
	}
	_, _ = conn.Write([]byte("pong"))
}

func (r *fakeRouter) HijackDNSPacket(_ context.Context, payload []byte, writer N.PacketWriter, metadata adapter.InboundContext) {
	r.dnsQueries <- metadata
	_ = writer.WritePacket(buf.As(append([]byte("answer to "), payload...)).ToOwned(), metadata.Destination)
}

type fakeNetworkManager struct {
	adapter.NetworkManager
	monitor *fakeMonitor
}

func (m *fakeNetworkManager) InterfaceFinder() control.InterfaceFinder {
	return control.NewDefaultInterfaceFinder()
}

func (m *fakeNetworkManager) InterfaceMonitor() tun.DefaultInterfaceMonitor {
	return m.monitor
}

type fakeMonitor struct {
	tun.DefaultInterfaceMonitor
	callbacks list.List[tun.DefaultInterfaceUpdateCallback]
}

func (m *fakeMonitor) RegisterCallback(callback tun.DefaultInterfaceUpdateCallback) *list.Element[tun.DefaultInterfaceUpdateCallback] {
	return m.callbacks.PushBack(callback)
}

func (m *fakeMonitor) UnregisterCallback(element *list.Element[tun.DefaultInterfaceUpdateCallback]) {
	m.callbacks.Remove(element)
}

// startShare attaches a Share to an in-memory TUN device and returns the network stack of a
// tethered device on its other end.
func startShare(t *testing.T, router adapter.Router, monitor *fakeMonitor) (*Share, *tun.Go) {
	t.Helper()
	var phoneSide, clientSide *tun.MemoryTun
	deliver := func(target **tun.MemoryTun) func(packets []*buf.Buffer) {
		return func(packets []*buf.Buffer) {
			for _, packet := range packets {
				_, _ = (*target).Write(packet.Bytes())
				packet.Release()
			}
		}
	}
	phoneSide = tun.NewMemoryTun(tun.MemoryTunOptions{MTU: testMTU, Outbound: deliver(&clientSide)})
	clientSide = tun.NewMemoryTun(tun.MemoryTunOptions{MTU: testMTU, Outbound: deliver(&phoneSide)})

	logger := log.NewNOPFactory().NewLogger("")
	client, err := tun.NewGo(tun.StackOptions{
		Context:    t.Context(),
		Tun:        clientSide,
		TunOptions: tun.Options{MTU: testMTU, Inet4Address: []netip.Prefix{phoneAddress}},
		Logger:     logger,
	})
	require.NoError(t, err)
	require.NoError(t, client.Start())
	t.Cleanup(func() { _ = client.Close() })

	share, err := attachDevice(t.Context(), phoneSide, Options{
		Router:         router,
		NetworkManager: &fakeNetworkManager{monitor: monitor},
		Logger:         logger,
		MTU:            testMTU,
		Address:        []netip.Prefix{phoneAddress},
		DNSAddress:     []netip.Addr{dnsServer},
	})
	require.NoError(t, err)
	t.Cleanup(func() { _ = share.Close() })
	return share, client
}

func receive(t *testing.T, channel <-chan adapter.InboundContext) adapter.InboundContext {
	t.Helper()
	select {
	case metadata := <-channel:
		return metadata
	case <-time.After(5 * time.Second):
		require.Fail(t, "the instance received nothing")
		return adapter.InboundContext{}
	}
}

func TestShareRoutesConnections(t *testing.T) {
	router := newFakeRouter()
	_, client := startShare(t, router, new(fakeMonitor))

	ctx, cancel := context.WithTimeout(t.Context(), 5*time.Second)
	defer cancel()
	conn, err := client.DialTCP(ctx, phoneAddress.Addr(), website)
	require.NoError(t, err)
	defer conn.Close()
	_, err = conn.Write([]byte("ping"))
	require.NoError(t, err)
	reply := make([]byte, len("pong"))
	require.NoError(t, conn.SetReadDeadline(time.Now().Add(5*time.Second)))
	_, err = conn.Read(reply)
	require.NoError(t, err)
	assert.Equal(t, "pong", string(reply))

	metadata := receive(t, router.connections)
	assert.Equal(t, InboundTag, metadata.Inbound)
	assert.Equal(t, C.TypeTun, metadata.InboundType)
	assert.Equal(t, website, metadata.Destination.AddrPort())
	assert.Empty(t, metadata.Protocol)
	// Without an owner set here, the router would ask Android for one on every connection.
	require.NotNil(t, metadata.ProcessInfo)
	assert.EqualValues(t, unknownUserID, metadata.ProcessInfo.UserId)
	assert.Empty(t, metadata.ProcessInfo.PackageNames)
}

func TestShareAnswersDNSItself(t *testing.T) {
	router := newFakeRouter()
	_, client := startShare(t, router, new(fakeMonitor))

	conn, err := client.DialUDP(netip.AddrPortFrom(phoneAddress.Addr(), 0), netip.AddrPortFrom(dnsServer, 53))
	require.NoError(t, err)
	defer conn.Close()
	_, err = conn.Write([]byte("query"))
	require.NoError(t, err)
	reply := make([]byte, 64)
	require.NoError(t, conn.SetReadDeadline(time.Now().Add(5*time.Second)))
	n, err := conn.Read(reply)
	require.NoError(t, err)
	assert.Equal(t, "answer to query", string(reply[:n]))

	metadata := receive(t, router.dnsQueries)
	assert.Equal(t, InboundTag, metadata.Inbound)
	assert.Equal(t, C.ProtocolDNS, metadata.Protocol)
}

func TestJudgeFlowTreatsOnlyItsOwnServersAsDNS(t *testing.T) {
	share := &Share{options: Options{Router: newFakeRouter(), DNSAddress: []netip.Addr{dnsServer}}}
	client := netip.AddrPortFrom(phoneAddress.Addr(), 40000)
	const (
		protocolTCP = 6
		protocolUDP = 17
	)

	assert.Equal(t, tun.ActionHijackDNS, share.JudgeFlow(protocolUDP, client, netip.AddrPortFrom(dnsServer, 53), nil).Action)
	assert.Equal(t, tun.ActionAccept, share.JudgeFlow(protocolTCP, client, netip.AddrPortFrom(dnsServer, 53), nil).Action)
	assert.Equal(t, tun.ActionAccept, share.JudgeFlow(protocolUDP, client, website, nil).Action)
}

func TestCloseStopsListeningForNetworkChanges(t *testing.T) {
	monitor := new(fakeMonitor)
	share, _ := startShare(t, newFakeRouter(), monitor)
	require.Equal(t, 1, monitor.callbacks.Len())

	require.NoError(t, share.Close())
	assert.Zero(t, monitor.callbacks.Len())
}

func TestTunOptionsSplitsAddressFamilies(t *testing.T) {
	inet6 := netip.MustParsePrefix("2001:db8::2/64")
	options := Options{MTU: testMTU, Address: []netip.Prefix{phoneAddress, inet6}}.tunOptions(3)

	assert.Equal(t, []netip.Prefix{phoneAddress}, options.Inet4Address)
	assert.Equal(t, []netip.Prefix{inet6}, options.Inet6Address)
	assert.Equal(t, 3, options.FileDescriptor)
}
