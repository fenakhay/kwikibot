package com.fenakhay.kwikibot.wiktionary

import com.fenakhay.polyglossa.Catalog

/**
 * A few languages, as `Module:JSON data` exports them: English, French and Romanian, Proto-Germanic, an
 * appendix-constructed language, a substrate, and an etymology-only variety of English.
 */
internal val TEST_CATALOG: Catalog =
    Catalog.fromExports(
        """
        {"en":{"1":"English","type":"regular"},"fr":{"1":"French","type":"regular"},
         "ro":{"1":"Romanian","type":"regular"},"mul":{"1":"Translingual","type":"regular"},
         "gem-pro":{"1":"Proto-Germanic","type":"reconstructed"},
         "art-blk":{"1":"Bolak","type":"appendix-constructed"},
         "qfa-sub-ibe":{"1":"Pre-Roman substrate of Iberia","3":"qfa-sub","type":"regular"}}
        """,
        "{}",
        """{"en-ear":{"1":"Early Modern English","parent":"en"}}""",
        """{"qfa-sub":{"1":"substrate"}}""",
        "{}",
        "{}",
    )

internal fun language(code: String) = requireNotNull(TEST_CATALOG[code]) { "no $code in the test catalog" }
