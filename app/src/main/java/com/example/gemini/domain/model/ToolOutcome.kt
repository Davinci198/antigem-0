package com.example.gemini.domain.model

/**
 * Explicit outcome of an operation whose result used to be sniffed from a
 * leading glyph in a (possibly translated) status string.
 *
 * Carried by the UI state instead of being derived from text, so colour and
 * glyph never depend on the current locale's wording or glyph placement.
 */
enum class ToolOutcome {
    Success,
    Failure,
    Unknown
}