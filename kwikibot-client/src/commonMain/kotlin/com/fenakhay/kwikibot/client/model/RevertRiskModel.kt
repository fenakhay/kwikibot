package com.fenakhay.kwikibot.client.model

/** Which of LiftWing's revert risk models scores a revision. */
public enum class RevertRiskModel(internal val modelName: String) {
    /**
     * `revertrisk-language-agnostic`: features any Wikipedia has, so it scores every language edition, and
     * scores several revisions in one request. Its model card suggests a probability above 0.9 where a
     * mistake is costly and 0.5 where missing a bad edit is.
     */
    LANGUAGE_AGNOSTIC("revertrisk-language-agnostic"),

    /**
     * `revertrisk-multilingual`: reads the text with a multilingual language model, which its model card says
     * does better on edits by unregistered editors. Trained on 47 language editions, slower, and more often
     * out of time.
     */
    MULTILINGUAL("revertrisk-multilingual"),
}
