package recommend

import (
	"math"
	"time"
)

// Daypart is a stretch of the user's local day. It names the "Your evening
// mix" row and keys the memoized feed, so a ranking built in the morning is
// not served in the evening. The taste lean itself does not use hard buckets
// but a smooth kernel over the hour of day, see hourLean.
type Daypart string

// The dayparts, with their local hours in weights.go.
const (
	DaypartMorning Daypart = "morning"
	DaypartDay     Daypart = "day"
	DaypartEvening Daypart = "evening"
	DaypartNight   Daypart = "night"
)

// DaypartAt returns the daypart of moment in the time zone moment carries.
func DaypartAt(moment time.Time) Daypart {
	hour := moment.Hour()
	switch {
	case hour >= daypartMorningStart && hour < daypartDayStart:
		return DaypartMorning
	case hour >= daypartDayStart && hour < daypartEveningStart:
		return DaypartDay
	case hour >= daypartEveningStart && hour < daypartNightStart:
		return DaypartEvening
	default:
		return DaypartNight
	}
}

// mixTitle is the row title of the daypart's mix.
func (daypart Daypart) mixTitle() string {
	return "Your " + string(daypart) + " mix"
}

// hourOfDay is the local time of day in hours, [0, 24).
func hourOfDay(moment time.Time) float64 {
	return float64(moment.Hour()) + float64(moment.Minute())/60 + float64(moment.Second())/3600
}

// circularHourDistance is the shortest distance between two hours of day,
// going around midnight if that is shorter.
func circularHourDistance(first, second float64) float64 {
	distance := math.Abs(first - second)
	return math.Min(distance, 24-distance)
}

// hourCloseness is the bell curve over the distance in hours: 1 at the same
// hour, falling off with daypartKernelWidthHours as its standard deviation.
func hourCloseness(distanceHours float64) float64 {
	width := daypartKernelWidthHours
	return math.Exp(-distanceHours * distanceHours / (2 * width * width))
}

// hourLean weighs a listening signal by how close the hour it happened at is
// to the hour of the request. The weights are rescaled so that, over the whole
// history, they add up to what the plain signals do: only the distribution
// over the day matters, so a history spread evenly over the day, or one that
// all happened at the current hour, leaves every track's weight where it was.
type hourLean struct {
	active   bool
	location *time.Location
	hour     float64
	// scale undoes the share of the weight the kernel takes away on average.
	scale float64
}

// newHourLean measures the listening history against now, which carries the
// user's time zone. Too few plays, or none near enough to count, give an
// inactive lean whose factor is always 1.
func newHourLean(signals []signal, now time.Time) hourLean {
	lean := hourLean{location: now.Location(), hour: hourOfDay(now), scale: 1}
	timedCount := 0
	totalWeight, closeWeight := 0.0, 0.0
	for _, entry := range signals {
		if !entry.timed {
			continue
		}
		timedCount++
		magnitude := math.Abs(entry.weight) * decayFactor(now.Sub(entry.at), AffinityHalfLife)
		totalWeight += magnitude
		closeWeight += magnitude * lean.closeness(entry.at)
	}
	if timedCount < daypartMinimumPlays || closeWeight <= 0 {
		return lean
	}
	lean.active = true
	lean.scale = totalWeight / closeWeight
	return lean
}

// closeness is how near the hour of at is to the request's hour, in [0, 1].
func (lean hourLean) closeness(at time.Time) float64 {
	return hourCloseness(circularHourDistance(hourOfDay(at.In(lean.location)), lean.hour))
}

// factor is what a signal's weight is multiplied by: 1 for signals that carry
// no hour, otherwise the all-day share plus the rescaled kernel share.
func (lean hourLean) factor(entry signal) float64 {
	if !lean.active || !entry.timed {
		return 1
	}
	nearShare := daypartBlend * lean.scale * lean.closeness(entry.at)
	return math.Min((1-daypartBlend)+nearShare, daypartMaxFactor)
}

// daypartReason explains a track by the mix of the daypart it was found for.
func daypartReason(daypart Daypart) Reason {
	return Reason{Kind: ReasonDaypart, EntityID: string(daypart), EntityName: string(daypart), Text: daypart.mixTitle()}
}

// daypartSeeds returns the strongest seeds that lean towards the current hour,
// or none when there are too few for a mix.
func (profile *Profile) daypartSeeds() []Seed {
	leaning := []Seed{}
	for _, seed := range profile.Seeds {
		if seed.lean >= daypartSeedLean {
			leaning = append(leaning, seed)
		}
	}
	if len(leaning) < daypartMixMinimumSeeds {
		return nil
	}
	return leaning[:min(daypartMixSeedLimit, len(leaning))]
}
