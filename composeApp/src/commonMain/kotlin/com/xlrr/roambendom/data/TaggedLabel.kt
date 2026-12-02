package com.xlrr.roambendom.data

sealed class TaggedLabel {
    data class PlainText(
        val text: String,
    ) : TaggedLabel()
    data class Link(
        val href: String,
        val text: String
    ) : TaggedLabel()

    data object LineBreaker : TaggedLabel()
}