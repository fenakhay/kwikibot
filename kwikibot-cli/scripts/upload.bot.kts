/**
 * Uploads files from this machine, each under its own name, or that name after --prefix.
 *
 * A directory named uploads the files in it, not those in directories within it. --description is the text of
 * each file's description page, or --description-file the file holding it.
 *
 * Nothing is uploaded without --save: the uploads are listed instead. A file already on the wiki under that
 * name is skipped, and an upload the wiki warns about is not published, unless --ignore-warnings says to go
 * ahead.
 */

val usage =
    "upload [--prefix TEXT] [--description TEXT | --description-file FILE] [--comment TEXT] " +
        "[--ignore-warnings] FILE..."

bot {
    val given =
        ScriptArguments(
            arguments,
            usage,
            valued = setOf("--prefix", "--description", "--description-file", "--comment"),
            flags = setOf("--ignore-warnings"),
        )
    if (given.rest.isEmpty()) given.fail("name the files to upload")
    val description =
        given.value("--description-file")?.let { name ->
            val file = java.io.File(name)
            if (!file.isFile) given.fail("--description-file $name is not a file")
            file.readText()
        } ?: given.value("--description")
    val ignoreWarnings = given.flag("--ignore-warnings")
    val comment = given.value("--comment").orEmpty()
    val prefix = given.value("--prefix").orEmpty()
    val files =
        given.rest.flatMap { name ->
            val file = java.io.File(name)
            when {
                file.isDirectory -> file.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }
                file.isFile -> listOf(file)
                else -> given.fail("$name is not a file or a directory")
            }
        }
    val byTitle = files.associateBy { wiki.namespaces.format(wiki.ref(prefix + it.name, Namespace.FILE).title) }
    if (byTitle.size != files.size) given.fail("two of the files would be uploaded under the same name")
    act(byTitle.keys.map { wiki.ref(it) }.asFlow()) { page ->
        val title = wiki.namespaces.format(page.title)
        val file = byTitle.getValue(title)
        if (!ignoreWarnings && wiki.pages.exists(page)) skip("$title already exists")
        PageAction("upload ${file.path} as $title") {
            val outcome =
                wiki.files.upload(
                    kotlinx.io.files.Path(file.path),
                    page,
                    comment,
                    description,
                    ignoreWarnings = ignoreWarnings,
                )
            when (outcome) {
                is com.fenakhay.kwikibot.model.file.UploadOutcome.Uploaded -> Unit
                is com.fenakhay.kwikibot.model.file.UploadOutcome.Warned ->
                    error("the wiki warned of ${outcome.warnings.keys.joinToString()}; not published")
                is com.fenakhay.kwikibot.model.file.UploadOutcome.Refused ->
                    error("the wiki refused it: ${outcome.code}, ${outcome.detail}")
            }
        }
    }
}
