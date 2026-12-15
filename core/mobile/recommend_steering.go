package mobile

import "github.com/letsmoe/drift/core/recommend"

// RecommendationSteering returns the stored recommend.Steering JSON,
// {"novelty", "energy"} with both in [-1, 1] (0 is neutral).
func (core *Core) RecommendationSteering() (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	steering, err := core.engine.Steering(core.ctx)
	return encodeResult(steering, err)
}

// SetRecommendationSteering stores how recommendations lean: novelty from -1
// (familiar) to 1 (new), energy from -1 (calm) to 1 (energetic). The memoized
// feed is dropped and the queue's upcoming autoplay and magic shuffle entries
// are replaced, so both follow the new steering; load the feed again afterwards.
func (core *Core) SetRecommendationSteering(novelty, energy float64) error {
	if core.engine == nil {
		return errRecommendUnavailable
	}
	err := core.engine.SetSteering(core.ctx, recommend.Steering{Novelty: novelty, Energy: energy})
	if err != nil {
		return err
	}
	core.queue.RefreshRecommendations()
	return nil
}
