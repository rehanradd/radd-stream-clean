package com.raddstream.app.player

import androidx.media3.common.PlaybackException

/**
 * Lane B (24 Dec 2026): the closed device-failure class for server
 * feedback and the version-tap diagnostic. Before this, every player
 * error that was not a plain network/timeout reported as "unknown" —
 * an upstream 403 on the segment/file request (the streaming-black
 * shape) was invisible to ranking, which counted it outside the host
 * column. Class + HTTP status only: never a URL, host, title or user
 * identifier, so the report stays anonymous link/host/band/class.
 */
object PlaybackErrorClass {

    const val NETWORK = "network"
    const val TIMEOUT = "timeout"
    const val HTTP_STATUS = "http_status"
    const val PARSE = "parse"
    const val DECODE = "decode"
    const val DRM = "drm"
    const val UNKNOWN = "unknown"

    /** Closed class for one Media3 error code (+ HTTP status when known). */
    fun of(errorCode: Int, httpStatus: Int = 0): String = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        -> NETWORK
        // Range/seek refused by the copy: host-owned, status rides along.
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> HTTP_STATUS
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        // The generic start/loader timeout the fallback door already
        // treats as a timeout (shouldTryNextRecipeHost) — it reported
        // "unknown" here, so ranking never saw the slow-copy shape.
        PlaybackException.ERROR_CODE_TIMEOUT,
        -> TIMEOUT
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        // A permission refusal is host-owned like a 403 (the download
        // classifier files 401 with the refusal family), never unknown.
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        -> HTTP_STATUS
        PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        -> PARSE
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
        // The audio sink could not start on this phone: a device
        // decode/render failure, not a dead copy or a network blip.
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        -> DECODE
        PlaybackException.ERROR_CODE_DRM_UNSPECIFIED,
        PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED,
        PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR,
        PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
        PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
        PlaybackException.ERROR_CODE_DRM_SYSTEM_ERROR,
        PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED,
        PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED,
        -> DRM
        // A status with no mapped code is still an HTTP refusal, not unknown.
        else -> if (httpStatus in 400..599) HTTP_STATUS else UNKNOWN
    }

    /** Version-tap diagnostic line: class (+ status), nothing else. */
    fun diagnosticLine(errorClass: String, httpStatus: Int): String =
        if (httpStatus in 100..599) "$errorClass $httpStatus" else errorClass

    /** HTTP status buried in the cause chain, 0 when none arrived. */
    fun httpStatusOf(error: PlaybackException): Int = httpStatusOf(error as Throwable)

    /**
     * Same walk for any failure shape (download manager, transfer):
     * Media3 wraps the HTTP refusal one or more causes deep, and a
     * top-level-only cast misclassifies a wrapped 403/404/410/429 as
     * a generic transient failure that retries forever. Self first,
     * then causes, depth-capped so a cyclic chain cannot spin.
     */
    fun httpStatusOf(error: Throwable?): Int {
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth < 16) {
            if (cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
                return cause.responseCode
            }
            cause = cause.cause
            depth++
        }
        return 0
    }

    /**
     * Log-safe player-error line for every player surface (service,
     * Detail inline, Live inline, preload): closed class + HTTP
     * status + Media3 code name only. Message, URL, host and title
     * stay out — the cause chain can carry a signed address.
     */
    fun diagnosticLine(error: PlaybackException): String =
        diagnosticLine(of(error.errorCode, httpStatusOf(error)), httpStatusOf(error)) +
            " code=" + error.errorCodeName
}
