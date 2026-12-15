package mobile

import (
	"fmt"
	"time"
)

// SetRecommendationTimeZone tells the recommendations where the user is, so they lean towards what
// is played at this time of day and name the "Your evening mix" row after the user's evening.
// timeZone is an IANA name such as "Europe/Berlin"; call it at startup and when the zone changes.
// Empty falls back to the zone of the process.
func (core *Core) SetRecommendationTimeZone(timeZone string) error {
	if core.engine == nil {
		return errRecommendUnavailable
	}
	if timeZone == "" {
		core.engine.SetLocation(nil)
		return nil
	}
	location, err := time.LoadLocation(timeZone)
	if err != nil {
		return fmt.Errorf("mobile: time zone %q: %w", timeZone, err)
	}
	core.engine.SetLocation(location)
	return nil
}

// RecommendedRows returns the ranked candidates grouped by reason as recommend.Row JSON.
func (core *Core) RecommendedRows(rowLimit, perRow int) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	rows, err := core.engine.Rows(core.ctx, rowLimit, perRow)
	return encodeResult(rows, err)
}

// RecommendedFeed returns one page of the ranked feed as recommend.Item JSON; refresh forces a re-rank.
func (core *Core) RecommendedFeed(limit, offset int, refresh bool) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	items, err := core.engine.Feed(core.ctx, limit, offset, refresh)
	return encodeResult(items, err)
}
