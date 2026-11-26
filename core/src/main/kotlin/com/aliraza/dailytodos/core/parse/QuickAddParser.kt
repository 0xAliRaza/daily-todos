package com.aliraza.dailytodos.core.parse

import com.aliraza.dailytodos.core.model.Priority

/**
 * Reads one typed line into a title, date, time, priority, list, repeat and planned length (PLAN.md section 7).
 *
 * Words are scanned left to right. At each word the matchers are tried in order and the first one whose
 * result still fits is taken: the first date and the first time win, and later ones stay in the title.
 * A line of recognised words alone is read as a title ("Monday").
 */
object QuickAddParser {
    private val matchers: List<Matcher> =
        TagMatchers.all + RepeatMatchers.all + DurationMatchers.all + TimeMatchers.combined + DateMatchers.all +
            TimeMatchers.all

    private val edgePunctuation = charArrayOf(',', ';', ':', '-', ' ')

    fun parse(input: QuickAddInput): ParseResult {
        val tokens = Tokenizer.tokenize(input.text)
        val ctx = ParseContext(tokens, input.now, input.dayFirst, input.listNames, input.weekStart)
        val accepted = scan(ctx, input.excluded)
        val title = titleWithout(tokens, accepted)
        if (accepted.isEmpty() || title.isEmpty()) return ParseResult(title = input.text.trim())

        val resolved = RepeatResolver.resolve(
            date = accepted.firstNotNullOfOrNull { it.date },
            time = accepted.firstNotNullOfOrNull { it.time },
            value = accepted.firstNotNullOfOrNull { it.repeat },
            now = input.now,
        )
        return ParseResult(
            title = title,
            date = resolved.date,
            time = resolved.time,
            priority = accepted.firstNotNullOfOrNull { it.priority } ?: Priority.NONE,
            listName = accepted.firstNotNullOfOrNull { it.listName },
            spans = accepted.map { Span(it.kind, charRange(tokens, it)) },
            newList = accepted.any { it.newList },
            repeat = resolved.repeat,
            duration = accepted.firstNotNullOfOrNull { it.duration },
        )
    }

    private fun scan(ctx: ParseContext, excluded: Set<IntRange>): List<Candidate> {
        val accepted = mutableListOf<Candidate>()
        var index = 0
        while (index < ctx.tokens.size) {
            val candidate = matchers.firstNotNullOfOrNull { matcher ->
                matcher.match(ctx, index)?.takeIf { fits(it, accepted) && !isExcluded(ctx, it, excluded) }
            }
            if (candidate == null) {
                index++
                continue
            }
            accepted += candidate
            // A day part may follow a repeat too: "every monday morning".
            if (candidate.kind == SpanKind.DATE || candidate.kind == SpanKind.REPEAT) ctx.dateEnd = candidate.end
            index = candidate.end
        }
        return accepted
    }

    /**
     * Each slot (date, time, priority, list, repeat, duration) is filled at most once. A day part's own time gives
     * way to a clock time already read ("10pm tonight"); the first time read is the one kept.
     */
    private fun fits(candidate: Candidate, accepted: List<Candidate>): Boolean {
        val hasDate = accepted.any { it.date != null }
        val hasTime = accepted.any { it.time != null }
        return when (candidate.kind) {
            SpanKind.DATE -> !hasDate
            SpanKind.TIME -> !hasTime
            SpanKind.DATE_TIME -> !hasDate && (!hasTime || candidate.timeYields)
            SpanKind.PRIORITY -> accepted.none { it.kind == SpanKind.PRIORITY }
            SpanKind.LIST -> accepted.none { it.kind == SpanKind.LIST }
            SpanKind.REPEAT, SpanKind.DURATION -> accepted.none { it.kind == candidate.kind }
        }
    }

    private fun isExcluded(ctx: ParseContext, candidate: Candidate, excluded: Set<IntRange>): Boolean {
        val range = charRange(ctx.tokens, candidate)
        return excluded.any { it.first <= range.last && range.first <= it.last }
    }

    private fun charRange(tokens: List<Token>, candidate: Candidate): IntRange =
        tokens[candidate.start].wordStart until tokens[candidate.end - 1].wordEnd

    private fun titleWithout(tokens: List<Token>, accepted: List<Candidate>): String {
        val consumed = accepted.flatMap { it.start until it.end }.toSet()
        return tokens.filterIndexed { index, _ -> index !in consumed }
            .joinToString(" ") { it.raw }
            .trim(*edgePunctuation)
    }
}
