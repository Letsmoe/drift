package library

import (
	"fmt"
	"time"
)

// RecapPeriod is a calendar period a recap can cover.
type RecapPeriod string

const (
	// RecapWeek runs from Monday 00:00 to the next Monday.
	RecapWeek RecapPeriod = "week"
	// RecapMonth runs from the first of the month to the first of the next.
	RecapMonth RecapPeriod = "month"
	// RecapYear runs from 1 January to the next 1 January.
	RecapYear RecapPeriod = "year"
)

// RecapOptions selects what a recap covers and what it is compared to.
type RecapOptions struct {
	// Since is inclusive, Until exclusive; both are required.
	Since time.Time
	Until time.Time
	// PreviousSince and PreviousUntil bound the comparison period. When both are zero the
	// period of the same length right before Since is used.
	PreviousSince time.Time
	PreviousUntil time.Time
	// Location decides which local day a play belongs to; nil means UTC.
	Location *time.Location
	// Limit is the length of each top list; zero means 10, at most 50.
	Limit int
}

// RecapOptionsFor returns the options for the calendar period around now. A period that is
// still running is compared to the same span of the previous period (so far this week
// against the same stretch of last week), not to the whole of it.
func RecapOptionsFor(period RecapPeriod, now time.Time, location *time.Location) (RecapOptions, error) {
	if location == nil {
		location = time.UTC
	}
	localNow := now.In(location)
	since, err := periodStart(period, localNow)
	if err != nil {
		return RecapOptions{}, err
	}
	until := shiftPeriod(period, since, 1)
	previousSince := shiftPeriod(period, since, -1)
	return RecapOptions{
		Since:         since,
		Until:         until,
		PreviousSince: previousSince,
		PreviousUntil: previousUntil(since, previousSince, localNow),
		Location:      location,
	}, nil
}

// previousUntil ends the comparison period as far into it as the current one has got.
func previousUntil(since, previousSince, now time.Time) time.Time {
	elapsed := now.Sub(since)
	comparable := previousSince.Add(elapsed)
	if comparable.After(since) {
		return since
	}
	return comparable
}

func periodStart(period RecapPeriod, moment time.Time) (time.Time, error) {
	location := moment.Location()
	switch period {
	case RecapWeek:
		daysSinceMonday := (int(moment.Weekday()) + 6) % 7
		return time.Date(moment.Year(), moment.Month(), moment.Day()-daysSinceMonday, 0, 0, 0, 0, location), nil
	case RecapMonth:
		return time.Date(moment.Year(), moment.Month(), 1, 0, 0, 0, 0, location), nil
	case RecapYear:
		return time.Date(moment.Year(), time.January, 1, 0, 0, 0, 0, location), nil
	}
	return time.Time{}, fmt.Errorf("library: unknown recap period %q", period)
}

// shiftPeriod moves the start of a period by whole periods; step is 1 or -1.
func shiftPeriod(period RecapPeriod, start time.Time, step int) time.Time {
	switch period {
	case RecapWeek:
		return start.AddDate(0, 0, 7*step)
	case RecapMonth:
		return start.AddDate(0, step, 0)
	}
	return start.AddDate(step, 0, 0)
}

// withDefaults validates the options and fills in the comparison period, location and limit.
func (options RecapOptions) withDefaults() (RecapOptions, error) {
	if options.Since.IsZero() || options.Until.IsZero() || !options.Until.After(options.Since) {
		return RecapOptions{}, fmt.Errorf("library: recap needs a range with Since before Until")
	}
	if options.Location == nil {
		options.Location = time.UTC
	}
	if options.PreviousSince.IsZero() && options.PreviousUntil.IsZero() {
		options.PreviousSince = options.Since.Add(-options.Until.Sub(options.Since))
		options.PreviousUntil = options.Since
	}
	options.Limit = recapLimit(options.Limit)
	return options, nil
}

const (
	defaultRecapLimit = 10
	maximumRecapLimit = 50
)

func recapLimit(requested int) int {
	if requested <= 0 {
		return defaultRecapLimit
	}
	return min(requested, maximumRecapLimit)
}
