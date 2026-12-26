package com.raddstream.app.data.downloads

/**
 * F3 `.part` atomic isolation (27 Dec 2026): file-target downloads
 * write `<fileName>.part` in the app-private downloads dir and only
 * rename to the final name after the existing sync + container
 * sniff + extractor probe + length gates pass, immediately before
 * the READY stamp. A kill mid-write therefore leaves partial bytes
 * under a `.part` name — never a final-name file that looks saved.
 * MediaStore rows are untouched: IS_PENDING is already their
 * atomic publish. READY rows are never renamed.
 */
internal const val PART_SUFFIX = ".part"

/** The in-progress name for a final download file name. */
internal fun partFileName(fileName: String): String =
    if (fileName.endsWith(PART_SUFFIX)) fileName else fileName + PART_SUFFIX

/** The final name for an in-progress (or already final) file name. */
internal fun finalFileName(fileName: String): String =
    fileName.removeSuffix(PART_SUFFIX)

/**
 * Both paths that can hold one download's bytes: the `.part` and
 * the final sibling. Remove/retry cleanup deletes both, so neither
 * a partial nor a renamed-but-unstamped file is orphaned.
 */
internal fun partSiblingPaths(path: String): List<String> =
    if (path.endsWith(PART_SUFFIX)) {
        listOf(path, path.removeSuffix(PART_SUFFIX))
    } else {
        listOf(path, path + PART_SUFFIX)
    }

/** What [prepareOutput] should hand the transfer for a file target. */
internal enum class PartTargetDecision {
    /** Write/resume the `.part` file as it stands. */
    USE_PART,

    /** Create a fresh empty `.part` (final orphan never adopted). */
    CREATE_PART,

    /** Legacy final-name partial: rename it to `.part`, then resume. */
    ADOPT_FINAL_TO_PART,

    /**
     * Kill window after the completion rename, before READY: the
     * final file already holds exactly the ledger's bytes. Hand it
     * back so the completion gates judge and stamp it — never
     * truncate or re-download proven bytes.
     */
    USE_FINAL_COMPLETED,

    /** READY row: its final file stands exactly as stamped. */
    USE_EXISTING_FINAL,
}

/**
 * Pure F3 target choice. [localName] is the file name the row's
 * stored localUri points at (null when the row has none or it is
 * not a file). Lengths are -1 when the file does not exist.
 * [ledgerBytes] is the row's recorded downloaded bytes — the only
 * length a completed final may match to be adopted, so an orphan
 * final from a deleted row is never spliced into a fresh download.
 */
internal fun partTargetDecision(
    isReady: Boolean,
    localName: String?,
    partLength: Long,
    finalLength: Long,
    ledgerBytes: Long,
): PartTargetDecision {
    if (isReady) return PartTargetDecision.USE_EXISTING_FINAL
    val partExists = partLength >= 0L
    val finalExists = finalLength >= 0L
    val finalCompleted = finalExists && ledgerBytes > 0L && finalLength == ledgerBytes
    return when {
        localName != null && localName.endsWith(PART_SUFFIX) -> when {
            partExists -> PartTargetDecision.USE_PART
            finalCompleted -> PartTargetDecision.USE_FINAL_COMPLETED
            else -> PartTargetDecision.CREATE_PART
        }
        // Legacy row pointing at its final name (pre-F3 partial), or
        // a row whose stored name is the final name under an older
        // container extension: the final file is this row's own.
        localName != null && finalExists && partExists -> when {
            partLength == ledgerBytes && ledgerBytes > 0L ->
                PartTargetDecision.USE_PART
            finalLength == ledgerBytes && ledgerBytes > 0L ->
                PartTargetDecision.ADOPT_FINAL_TO_PART
            partLength >= finalLength -> PartTargetDecision.USE_PART
            else -> PartTargetDecision.ADOPT_FINAL_TO_PART
        }
        // A legacy final whose length equals the ledger is still
        // unproven until the completion gates judge it: adopt to
        // .part so the rename, not the old name, publishes it.
        localName != null && finalExists ->
            PartTargetDecision.ADOPT_FINAL_TO_PART
        partExists -> PartTargetDecision.USE_PART
        finalCompleted -> PartTargetDecision.USE_FINAL_COMPLETED
        else -> PartTargetDecision.CREATE_PART
    }
}
