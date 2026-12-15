package mobile

import (
	"fmt"
	"time"

	"github.com/letsmoe/drift/core/library"
)

// Recap returns the listening recap of the current calendar period as library.Recap JSON.
// period is "week" (from Monday), "month" or "year"; timeZone is an IANA name such as
// "Europe/Berlin" that decides where the days begin (empty means UTC); limit is the length of
// each top list, 0 for the default. The period so far is compared to the same span of the one before.
func (core *Core) Recap(period, timeZone string, limit int) (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	location, err := recapLocation(timeZone)
	if err != nil {
		return "", err
	}
	recap, err := lib.PeriodRecap(core.ctx, library.RecapPeriod(period), location, limit)
	return encodeResult(recap, err)
}

// RecapRange returns the recap of an arbitrary range as library.Recap JSON. since is inclusive,
// until exclusive, both RFC 3339; the comparison is the range of the same length right before.
func (core *Core) RecapRange(since, until, timeZone string, limit int) (string, error) {
	lib, err := core.requireLibrary()
	if err != nil {
		return "", err
	}
	location, err := recapLocation(timeZone)
	if err != nil {
		return "", err
	}
	sinceTime, err := time.Parse(time.RFC3339, since)
	if err != nil {
		return "", fmt.Errorf("mobile: recap since %q: %w", since, err)
	}
	untilTime, err := time.Parse(time.RFC3339, until)
	if err != nil {
		return "", fmt.Errorf("mobile: recap until %q: %w", until, err)
	}
	recap, err := lib.Recap(core.ctx, library.RecapOptions{Since: sinceTime, Until: untilTime, Location: location, Limit: limit})
	return encodeResult(recap, err)
}

func recapLocation(timeZone string) (*time.Location, error) {
	if timeZone == "" {
		return time.UTC, nil
	}
	location, err := time.LoadLocation(timeZone)
	if err != nil {
		return nil, fmt.Errorf("mobile: time zone %q: %w", timeZone, err)
	}
	return location, nil
}
