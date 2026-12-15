package innertube

import (
	"context"
	"strconv"

	"github.com/letsmoe/drift/core/music"
)

// heatmapMarkerType is the markers list that holds the "most replayed" curve.
const heatmapMarkerType = "MARKER_TYPE_HEATMAP"

type heatMapResponse struct {
	FrameworkUpdates struct {
		EntityBatchUpdate struct {
			Mutations []struct {
				Payload struct {
					MacroMarkersListEntity *macroMarkersListEntity
				}
			}
		}
	}
}

type macroMarkersListEntity struct {
	ExternalVideoID string
	MarkersList     struct {
		MarkerType string
		Markers    []struct {
			StartMillis              string
			DurationMillis           string
			IntensityScoreNormalized float64
		}
	}
}

// HeatMap returns YouTube's "most replayed" curve of videoID, in playback
// order. It is empty for videos YouTube has too few replays for, which is
// common for music-only uploads. The curve comes from the watch-next response
// of the WEB profile, whose payload is large (hundreds of kilobytes), so
// callers should cache the result.
func (client *Client) HeatMap(ctx context.Context, videoID string) ([]music.HeatMarker, error) {
	call, err := client.visitorCall(ctx, Web, "next", func(context requestContext) any {
		return nextRequest{Context: context, VideoID: videoID}
	})
	if err != nil {
		return nil, err
	}

	var response heatMapResponse
	if err := client.post(ctx, call, &response); err != nil {
		return nil, err
	}
	return parseHeatMap(response), nil
}

func parseHeatMap(response heatMapResponse) []music.HeatMarker {
	for _, mutation := range response.FrameworkUpdates.EntityBatchUpdate.Mutations {
		entity := mutation.Payload.MacroMarkersListEntity
		if entity == nil || entity.MarkersList.MarkerType != heatmapMarkerType {
			continue
		}
		return heatMarkers(entity)
	}
	return []music.HeatMarker{}
}

func heatMarkers(entity *macroMarkersListEntity) []music.HeatMarker {
	markers := make([]music.HeatMarker, 0, len(entity.MarkersList.Markers))
	for _, marker := range entity.MarkersList.Markers {
		startMillis, startErr := strconv.ParseInt(marker.StartMillis, 10, 64)
		durationMillis, durationErr := strconv.ParseInt(marker.DurationMillis, 10, 64)
		if startErr != nil || durationErr != nil || durationMillis <= 0 {
			continue
		}
		markers = append(markers, music.HeatMarker{
			StartMillis:    startMillis,
			DurationMillis: durationMillis,
			Intensity:      marker.IntensityScoreNormalized,
		})
	}
	return markers
}
