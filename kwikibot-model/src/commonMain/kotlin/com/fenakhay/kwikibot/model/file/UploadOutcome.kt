package com.fenakhay.kwikibot.model.file

import com.fenakhay.kwikibot.model.title.Title

/**
 * What became of an upload.
 *
 * Warnings are their own case rather than an error, because most of them are advisory — a duplicate name, a
 * file already on Commons, a badly formatted name — and the caller has to decide. The file is already on the
 * server when they arrive: publishing it is one more call with the [Warned.fileKey], not another upload.
 */
public sealed interface UploadOutcome {

    /** The file is on the wiki. */
    public data class Uploaded(
        /** The title the file now has, which is not always the one that was asked for. */
        val title: Title.Local,
        /** What the wiki knows about the stored file, absent when it did not say. */
        val info: FileInfo?,
    ) : UploadOutcome

    /**
     * The wiki accepted the bytes but wants the warnings acknowledged.
     *
     * @param warnings by kind: `duplicate`, `exists`, `badfilename`, `was-deleted`.
     * @param fileKey names the stashed upload, so publishing it costs no second transfer.
     */
    public data class Warned(
        val warnings: Map<String, String>,
        val fileKey: String?,
    ) : UploadOutcome {
        /** Whether the only complaint is that an identical file is already here. */
        val isDuplicateOnly: Boolean
            get() = warnings.keys.isNotEmpty() && warnings.keys.all { it in DUPLICATE_KINDS }

        private companion object {
            private val DUPLICATE_KINDS = setOf("duplicate", "exists-normalized", "duplicate-archive")
        }
    }

    /** The wiki refused the upload, and said why. */
    public data class Refused(
        /** The wiki's code for the refusal, which is the part worth branching on. */
        val code: String,
        /** Its text for a person. */
        val detail: String,
    ) : UploadOutcome
}
