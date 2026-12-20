package com.fenakhay.kwikibot.client.model.dump

import org.kotlincrypto.core.digest.Digest
import org.kotlincrypto.hash.sha1.SHA1
import org.kotlincrypto.hash.sha2.SHA256

/** What a dump file must hash to, by the algorithm its release gives. */
internal class Checksum(val algorithm: Algorithm, val hex: String) {

    /** The algorithms a dump server gives sums in. */
    enum class Algorithm {
        SHA256,
        SHA1,
    }

    /** A new digest to feed a file's bytes to. */
    fun digest(): Digest =
        when (algorithm) {
            Algorithm.SHA256 -> SHA256()
            Algorithm.SHA1 -> SHA1()
        }

    /** Whether [digest], fed a whole file, says it is this file. */
    fun matches(digest: Digest): Boolean = digest.digest().toHexString() == hex

    override fun toString(): String = "${algorithm.name.lowercase()}:$hex"

    companion object {
        /** What [file] must hash to, SHA-256 when its release gives both. */
        fun of(file: DumpFile): Checksum {
            val sha256 = file.sha256
            if (sha256 != null) return Checksum(Algorithm.SHA256, sha256)
            val sha1 =
                file.sha1
                    ?: throw IllegalArgumentException("${file.name} has no checksum to download it against")
            return Checksum(Algorithm.SHA1, sha1)
        }

        /** A checksum written by [toString], or `null` when [text] is not one. */
        fun parse(text: String): Checksum? {
            val algorithm = Algorithm.entries.firstOrNull { text.startsWith("${it.name.lowercase()}:") }
            return algorithm?.let { Checksum(it, text.substringAfter(':')) }
        }
    }
}
