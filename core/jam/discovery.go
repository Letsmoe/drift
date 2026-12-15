package jam

// Service type of a jam on the local network (DNS-SD, over mDNS).
const (
	serviceType      = "_driftjam._tcp"
	serviceDomain    = "local."
	propertyVersion  = "v"
	propertyHostName = "name"
)

// Announcement is what a host puts on the local network.
type Announcement struct {
	// Instance is unique per session, so two hosts with one name stay apart.
	Instance string
	Port     int
	// HostName is the host's display name, shown to guests looking for a jam.
	HostName string
}

// Nearby is a jam a guest can join.
type Nearby struct {
	// ID is the announced instance.
	ID   string `json:"id"`
	Name string `json:"name"`
	// Address is "ip:port", where the host listens.
	Address string `json:"address"`
}

// DiscoveryEvent says a jam appeared or went away.
type DiscoveryEvent struct {
	Nearby Nearby
	Gone   bool
}

// Discovery lets hosts be found on the local network. The default implementation
// is pure-Go mDNS; Android hands in NsdManager instead because the Go resolver
// cannot list network interfaces there.
type Discovery interface {
	// Advertise announces a jam until stop is called.
	Advertise(announcement Announcement) (stop func(), err error)
	// Browse reports jams appearing and going away until stop is called.
	Browse(onEvent func(DiscoveryEvent)) (stop func(), err error)
}
