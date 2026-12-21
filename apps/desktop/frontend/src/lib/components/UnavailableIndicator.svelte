<script lang="ts">
	import { Icon } from '@neoworks/svelte-gpui/ui';
	import { appearance } from '#lib/appearance.svelte.ts';
	import { prohibit } from '#lib/icons.ts';
	import { unavailableSongs } from '#lib/player/unavailableSongs.svelte.ts';

	let { videoId, size = 14 }: { videoId: string; size?: number } = $props();
</script>

{#if unavailableSongs.isUnavailable(videoId)}
	<Icon svg={prohibit} {size} color={appearance.dim} style={{ shrink: 0 }} />
{/if}
