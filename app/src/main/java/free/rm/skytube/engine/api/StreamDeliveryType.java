package free.rm.skytube.engine.api;

/**
 * Delivery mechanism of a playable video stream.
 */
public enum StreamDeliveryType {
    /** Single muxed container carrying both video and audio. */
    PROGRESSIVE,
    /** Video-only stream requiring MergingMediaSource with a matching AudioTrackInfo. */
    SEPARATED_AV,
    /** DASH MPD manifest URL. */
    DASH_MANIFEST,
    /** HLS M3U8 manifest URL. */
    HLS_MANIFEST
}
