package com.fenakhay.kwikibot.client.model.dump

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * What a cache knows of the releases in one directory, kept beside them in `.kwikibot.json`: for each set
 * fetched there, every file it is made of, what each must hash to, and when each was checked.
 *
 * A legacy dump's directory can hold its articles and its multistream dump both, so entries are kept by set.
 * Which files are complete is not stored but seen: a file is only moved into place once it hashes to its sum.
 */
internal class Manifest(val sets: MutableMap<String, Entry> = mutableMapOf()) {

    /** One set's files, where they came from and when. */
    class Entry(
        val source: String,
        val fetchedAt: String,
        val files: List<DumpFile>,
        val verifiedAt: MutableMap<String, String>,
    )

    /** The manifest as it is written to disk. */
    fun toJson(): String = buildJsonObject {
        putJsonObject(SETS) {
            sets.forEach { [set, entry] ->
                putJsonObject(set) {
                    put(SOURCE, entry.source)
                    put(FETCHED, entry.fetchedAt)
                    putJsonObject(FILES) {
                        entry.files.forEach { file ->
                            putJsonObject(file.name) {
                                file.size?.let { put(SIZE, it) }
                                put(CHECKSUM, Checksum.of(file).toString())
                                entry.verifiedAt[file.name]?.let { put(VERIFIED, it) }
                            }
                        }
                    }
                }
            }
        }
    }
        .toString()

    companion object {
        /** Where a directory's manifest is kept. */
        fun pathIn(directory: Path): Path = Path(directory, FILE)

        /** The manifest of [directory], empty when there is none or it cannot be read. */
        fun read(directory: Path): Manifest {
            val text = readSmall(pathIn(directory)) ?: return Manifest()
            val root =
                runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return Manifest()
            val sets = root[SETS] as? JsonObject ?: return Manifest()
            return Manifest(
                sets
                    .mapNotNull { [set, value] -> entryOf(value as? JsonObject)?.let { set to it } }
                    .toMap()
                    .toMutableMap()
            )
        }

        private fun entryOf(entry: JsonObject?): Entry? {
            val files = entry?.get(FILES) as? JsonObject ?: return null
            val verified = mutableMapOf<String, String>()
            val parsed = files.mapNotNull { [name, value] ->
                val file = value as? JsonObject ?: return@mapNotNull null
                val checksum =
                    file[CHECKSUM]?.let { it.jsonPrimitive.contentOrNull }?.let(Checksum::parse)
                        ?: return@mapNotNull null
                file[VERIFIED]?.let { it.jsonPrimitive.contentOrNull }?.let { verified[name] = it }
                DumpFile(
                    runCatching { Catalog.requireName(name) }.getOrNull() ?: return@mapNotNull null,
                    file[SIZE]?.let { it.jsonPrimitive.longOrNull },
                    sha256 = checksum.hex.takeIf { checksum.algorithm == Checksum.Algorithm.SHA256 },
                    sha1 = checksum.hex.takeIf { checksum.algorithm == Checksum.Algorithm.SHA1 },
                )
            }
            val source = entry[SOURCE]?.let { it.jsonPrimitive.contentOrNull }.orEmpty()
            val fetched = entry[FETCHED]?.let { it.jsonPrimitive.contentOrNull }.orEmpty()
            return Entry(source, fetched, Catalog.ordered(parsed), verified)
        }

        /** Writes [manifest] for [directory], or removes the file when it holds nothing. */
        suspend fun write(directory: Path, manifest: Manifest) {
            if (manifest.sets.isEmpty()) SystemFileSystem.delete(pathIn(directory), mustExist = false)
            else writeWhole(pathIn(directory), manifest.toJson())
        }

        private const val FILE = ".kwikibot.json"
        private const val SETS = "sets"
        private const val SOURCE = "source"
        private const val FETCHED = "fetchedAt"
        private const val FILES = "files"
        private const val SIZE = "size"
        private const val CHECKSUM = "checksum"
        private const val VERIFIED = "verifiedAt"
    }
}
