package com.aliraza.dailytodos.ui.components

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.core.model.ClockFormat
import com.aliraza.dailytodos.core.model.Priority
import com.aliraza.dailytodos.core.model.Repeat
import com.aliraza.dailytodos.core.parse.ParseResult
import com.aliraza.dailytodos.core.parse.Span
import com.aliraza.dailytodos.core.parse.SpanKind
import com.aliraza.dailytodos.ui.theme.tokens
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/**
 * A tap that drops the cursor inside a recognised word, without changing the text, means "don't read
 * this word". Returns that word's range. The word's edges don't count, so placing the cursor after a
 * word to keep typing never un-recognises it.
 */
internal fun tappedSpan(before: TextFieldValue, after: TextFieldValue, spans: List<IntRange>): IntRange? {
    if (before.text != after.text || before.selection == after.selection || !after.selection.collapsed) return null
    val at = after.selection.start
    return spans.firstOrNull { at > it.first && at <= it.last }
}

/**
 * What the add bar's chips hold where the line says nothing of that kind: the screen's pre-set (Today's or
 * the picked day, the open list) or a pick from a chip. A recognised word typed in the line wins over it.
 */
data class AddPicks(
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val repeat: Repeat? = null,
    val priority: Priority = Priority.NONE,
    val listName: String? = null,
    val duration: Duration? = null,
)

/**
 * The task the line and the chips describe together: of each kind, what the line says wins, else the
 * chip's value. A repeat with no date starts on its first day from [today].
 */
fun ParseResult.withPicks(picks: AddPicks, today: LocalDate): ParseResult {
    val typedDate = date != null
    val rule = repeat ?: picks.repeat
    val day = if (typedDate) date else picks.date
    return copy(
        date = day ?: rule?.first(today),
        time = if (typedDate) time else picks.time,
        repeat = rule,
        priority = priority.takeIf { it != Priority.NONE } ?: picks.priority,
        listName = listName ?: picks.listName,
        newList = newList && listName != null,
        duration = duration ?: picks.duration,
    )
}

/**
 * What is being typed in the add bar, the words the user tapped to un-recognise, and the chips' [picks].
 * An exclusion is kept only while the same text still sits at its place, so editing elsewhere does not
 * drop it.
 */
@Stable
class QuickAddState {
    var value by mutableStateOf(TextFieldValue(""))
        private set
    val text: String get() = value.text
    var excluded by mutableStateOf(emptyMap<IntRange, String>())
        private set

    /** Whether the add bar has the keyboard; while it does, a tap anywhere else closes it. */
    var focused by mutableStateOf(false)
        private set

    /** Whether the add bar is shown. The + button opens it; losing the keyboard closes it, keeping the draft. */
    var open by mutableStateOf(false)
        private set

    /** A date sheet or menu is open over the bar; it takes the keyboard but mustn't close the bar. */
    var picking by mutableStateOf(false)

    /** The chips' values: the screen's pre-set until the user picks; see [AddPicks]. */
    var picks by mutableStateOf(AddPicks())
        private set

    /** What a fresh line's chips start with, from where the bar was opened; see [show]. */
    private var presets = AddPicks()

    /** The line read by [parse], with the [excluded] words left as title. */
    fun read(excluded: Set<IntRange>, parse: (String, Set<IntRange>) -> ParseResult): ParseResult =
        parse(text, excluded)

    /**
     * Opens the bar. [presets] say where it was opened from (the picked day, the open list) and fill the
     * chips of a fresh line; the line itself starts empty. A draft of the user's own is kept, picks too.
     */
    fun show(presets: AddPicks = AddPicks()) {
        this.presets = presets
        open = true
        if (text.isBlank()) {
            picks = presets
            fresh()
        }
    }

    /**
     * A pick from a chip: [next] holds it, and the typed words that said the same kind of thing
     * ([replacing]) leave the line, so the chip is the one place it is said.
     */
    fun pick(next: AddPicks, replacing: List<IntRange> = emptyList()) {
        if (replacing.isNotEmpty()) put("", replacing)
        picks = next
    }

    /** Closes the bar and keeps the draft, so opening it again carries on where the user was. */
    fun close() {
        open = false
    }

    /** Called as the field gains or loses focus. Only losing it closes the bar, not the unfocused start. */
    fun focusChanged(isFocused: Boolean) {
        if (focused && !isFocused && !picking) open = false
        focused = isFocused
    }

    /**
     * Writes [words] picked by hand into the line, in place of the [replacing] ranges that said the same
     * kind of thing, and puts the cursor after them so typing carries on.
     */
    fun put(words: String, replacing: List<IntRange>) {
        val (line, moved) = squeeze(text, replacing)
        val next = listOf(
            line,
            words,
        ).filter { it.isNotEmpty() }.joinToString(" ").let { if (it.isEmpty()) it else "$it " }
        value = TextFieldValue(next, TextRange(next.length))
        // Words switched off stay off at their new place; one that was removed or changed is forgotten.
        excluded = excluded.mapNotNull { (range, word) ->
            val start = moved.getOrNull(range.first) ?: -1
            val end = moved.getOrNull(range.last) ?: -1
            val at = start..end
            (at to word).takeIf { start >= 0 && end >= start && next.length > end && next.substring(at) == word }
        }.toMap()
    }

    /**
     * [recognised] holds the ranges of the words read from the text before this edit. A tap inside one
     * un-recognises it; a tap inside a word un-recognised earlier brings it back. Either way the cursor
     * moves to the word's end, so the next tap on it is a fresh tap. [tied] are the date and time words:
     * they make one moment, so a tap on any of them switches them all.
     */
    fun edit(next: TextFieldValue, recognised: List<IntRange> = emptyList(), tied: List<IntRange> = emptyList()) {
        val on = tappedSpan(value, next, recognised)
        val off = tappedSpan(value, next, excluded.keys.toList())
        value = (on ?: off)?.let { next.copy(selection = TextRange(it.last + 1)) } ?: next
        val typed = next.text
        excluded = excluded.filter { (range, word) -> typed.length > range.last && typed.substring(range) == word }
        on?.let { if (it in tied) tied.forEach(::exclude) else exclude(it) }
        off?.let { if (it in tied) tied.forEach(::include) else include(it) }
    }

    fun exclude(range: IntRange) {
        if (text.length > range.last) excluded = excluded + (range to text.substring(range))
    }

    fun include(range: IntRange) {
        excluded = excluded.filterKeys { it != range }
    }

    /** "No date": takes the typed date and time [words] out and empties the Date chip, so it's undated. */
    fun noDate(words: List<IntRange>) = pick(picks.copy(date = null, time = null), words)

    /** Takes the typed length [words] out and drops the picked one, so no length is planned. */
    fun noDuration(words: List<IntRange>) = pick(picks.copy(duration = null), words)

    /** Ends a pick and starts the next line afresh, its chips back on the screen's pre-sets. */
    fun clear() {
        picks = presets
        fresh()
        picking = false
    }

    private fun fresh() {
        value = TextFieldValue("")
        excluded = emptyMap()
    }
}

/**
 * When the task will be due, as the chips show it. [on] is false for a typed date the user switched off,
 * so the chip can grey it. [words] are the typed words behind it (as excluded ranges when off).
 */
data class Due(val date: LocalDate, val time: LocalTime?, val on: Boolean, val words: List<IntRange>)

/** Typed date and time words the user switched off. */
fun switchedOffWhen(all: ParseResult, excluded: Set<IntRange>): List<IntRange> =
    excluded.filter { off -> all.spans.any { it.kind in WHEN_KINDS && it.range.overlaps(off) } }

private fun IntRange.overlaps(other: IntRange): Boolean = first <= other.last && other.first <= last

/**
 * Picks when the task is due. A date read from the text wins; next comes a typed date the user switched
 * off, greyed. [all] is the same text parsed with nothing excluded.
 */
fun due(parsed: ParseResult, all: ParseResult, excluded: Set<IntRange>): Due? {
    val read = parsed.spans.filter { it.kind in WHEN_KINDS }.map(Span::range)
    val off = switchedOffWhen(all, excluded)
    val switchedOff = all.date?.takeIf { off.isNotEmpty() }
    return parsed.date?.let { Due(it, parsed.time, on = true, words = read) }
        ?: switchedOff?.let { Due(it, all.time, on = false, words = off) }
}

/**
 * What the Date chip says about the date the task will get, typed or picked: "Today", "Tomorrow, 4:00 PM",
 * "Friday", "28 Dec", the day as the rest of the app names it, then the planned length ("Today · 1 h").
 * Null with neither; the chip then just offers one.
 */
internal fun dateChipLabel(
    date: LocalDate?,
    time: LocalTime?,
    today: LocalDate,
    clock: ClockFormat,
    resources: Resources,
    locale: Locale,
    duration: Duration? = null,
): String? {
    val day = date?.let {
        val at = time?.let { formatTime(it, clock, locale) }
        listOfNotNull(dayLabel(it, today, resources, locale), at).joinToString(", ")
    }
    val length = duration?.let { durationText(it, resources) }
    return listOfNotNull(day, length).joinToString(" · ").ifEmpty { null }
}

/**
 * The add bar: the line, which grows to three lines before it scrolls, and send; under it the chips.
 * Words the parser read are highlighted in place, and tapping one un-recognises it. The chips show what
 * the task will get: a typed word's value, else the chip's own (the screen's pre-set or a pick).
 *
 * The bar is forgiving to touch: a tap anywhere on it, or on the soft fade just above it, gives the
 * keyboard back to the line instead of falling through to the list behind and closing the bar.
 */
@Composable
fun QuickAddBar(
    state: QuickAddState,
    parsed: ParseResult,
    due: Due?,
    today: LocalDate,
    placeholder: String,
    options: AddOptions,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.tokens
    // The bar opens from the + button, so it comes with the keyboard, and gets it back after a picker.
    val requester = remember { FocusRequester() }
    LaunchedEffect(state.picking) { if (!state.picking) requester.requestFocus() }
    val shape = RoundedCornerShape(topStart = BAR_CORNER, topEnd = BAR_CORNER)
    Column(modifier.fillMaxWidth().keepsTyping(requester)) {
        // The list fades out under the bar, which sets the bar apart and widens what counts as a tap on it.
        Spacer(
            Modifier.fillMaxWidth().height(FADE_HEIGHT)
                .background(Brush.verticalGradient(listOf(Color.Transparent, tokens.background))),
        )
        Column(Modifier.fillMaxWidth().shadow(BAR_ELEVATION, shape).clip(shape).background(tokens.sheet)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, top = 10.dp, end = 12.dp, bottom = 2.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                LineField(state, parsed, due, placeholder, requester, onSubmit, Modifier.weight(1f))
                // Words alone, typed or started with, make no task, so there is nothing to send yet.
                if (parsed.title.isNotBlank()) SendButton(onSubmit)
            }
            AddOptionsRow(state, parsed, parsed.withPicks(state.picks, today), due, today, options)
        }
    }
    // A picker open when the bar goes away (say, a notification opens another screen) mustn't stay "open".
    DisposableEffect(state) { onDispose { state.picking = false } }
}

private val FADE_HEIGHT = 24.dp
private val BAR_CORNER = 28.dp
private val BAR_ELEVATION = 6.dp

/** As tall as the send button, so a one-line field sits level with it. */
private val FIELD_MIN_HEIGHT = 48.dp

/** The line grows this many lines before it scrolls, so the title stays in view. */
private const val MAX_LINES = 3

/** The line's text: a touch larger than body text, since it is what the bar is for. */
@Composable
private fun lineStyle(): TextStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 26.sp)

/**
 * Taps on the bar that no control inside takes (the gaps, the fade) put the cursor back in the line.
 * Without it they would reach the list behind, whose keyboard guard closes the bar.
 */
private fun Modifier.keepsTyping(requester: FocusRequester): Modifier =
    pointerInput(requester) { detectTapGestures { requester.requestFocus() } }

/**
 * The typed line. It never scrolls by itself: the box around it does once it passes [MAX_LINES], so the
 * highlights drawn behind the words always sit under them.
 */
@Composable
private fun LineField(
    state: QuickAddState,
    parsed: ParseResult,
    due: Due?,
    placeholder: String,
    requester: FocusRequester,
    onSubmit: () -> Unit,
    modifier: Modifier,
) {
    val tokens = MaterialTheme.tokens
    val style = lineStyle()
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val most = maxOf(lineHeight * MAX_LINES, FIELD_MIN_HEIGHT)
    Box(modifier.heightIn(max = most).verticalScroll(rememberScrollState())) {
        Box(Modifier.heightIn(min = FIELD_MIN_HEIGHT), contentAlignment = Alignment.CenterStart) {
            if (state.text.isEmpty()) {
                Text(placeholder, style = style, color = tokens.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = state.value,
                // A pasted line break would make a second line the parser never reads, so it becomes a space.
                onValueChange = { next ->
                    val flat = next.copy(text = next.text.replace('\n', ' '))
                    state.edit(flat, parsed.spans.map(Span::range), due?.words.orEmpty())
                },
                textStyle = style.copy(color = tokens.ink),
                cursorBrush = SolidColor(tokens.accent),
                visualTransformation = SpanHighlight(
                    parsed.spans,
                    SpanStyle(color = tokens.onAccentContainer),
                ),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send,
                ),
                keyboardActions = KeyboardActions(onSend = { onSubmit() }),
                onTextLayout = { layout = it },
                modifier = Modifier.fillMaxWidth().focusRequester(requester)
                    .onFocusChanged { state.focusChanged(it.isFocused) }
                    .drawBehind {
                        layout?.let {
                            drawTokens(
                                it,
                                parsed.spans,
                                tokens.highlight,
                                style.fontSize.toPx(),
                            )
                        }
                    },
            )
        }
    }
}

/**
 * What the add bar's pickers offer: every list by name, and the list the task goes to as things stand
 * (a typed tag, else the open list, else the default), shown on the list chip.
 */
data class AddOptions(val lists: List<String>, val target: String)

/**
 * The date, repeat, priority and list, showing what the task will get ([resolved]). A pick sets the chip
 * and takes any typed words of the same kind out of the line ([parsed] says where they are).
 */
@Composable
private fun AddOptionsRow(
    state: QuickAddState,
    parsed: ParseResult,
    resolved: ParseResult,
    due: Due?,
    today: LocalDate,
    options: AddOptions,
) {
    var menu by remember { mutableStateOf<AddMenu?>(null) }
    val open = { next: AddMenu ->
        state.picking = true
        menu = next
    }
    val close = {
        menu = null
        state.picking = false
    }
    fun spans(vararg kinds: SpanKind) = parsed.spans.filter { it.kind in kinds }.map(Span::range)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DateChip(resolved, today, onOpen = { open(AddMenu.DATE) }) {
            // The × clears the date first; on a chip showing only a length, it clears that.
            if (resolved.date != null) {
                state.noDate(
                    due?.words.orEmpty(),
                )
            } else {
                state.noDuration(spans(SpanKind.DURATION))
            }
        }
        Box {
            val repeat = resolved.repeat
            AppChip(
                label = repeat?.let { repeatLabel(it) } ?: stringResource(R.string.repeat_title),
                onClick = { open(AddMenu.REPEAT) },
                icon = AppIcons.Repeat,
                set = repeat != null,
                onClear = {
                    state.pick(
                        state.picks.copy(repeat = null),
                        spans(SpanKind.REPEAT),
                    )
                }.takeIf { repeat != null },
                clearLabel = stringResource(R.string.add_chip_clear_repeat),
            )
            DropdownMenu(menu == AddMenu.REPEAT, onDismissRequest = close) {
                repeatPresets(resolved.date ?: today).forEach { preset ->
                    DropdownMenuItem(text = { Text(repeatLabel(preset)) }, onClick = {
                        state.pick(state.picks.copy(repeat = preset), spans(SpanKind.REPEAT))
                        close()
                    })
                }
            }
        }
        Box {
            val level = resolved.priority.takeIf { it != Priority.NONE }
            AppChip(
                label = level?.let { stringResource(R.string.priority_short, it.level) }
                    ?: stringResource(R.string.add_option_priority),
                onClick = { open(AddMenu.PRIORITY) },
                icon = AppIcons.Flag,
                set = level != null,
                iconTint = level?.let { priorityColor(it) },
            )
            PriorityMenu(menu == AddMenu.PRIORITY, close) { picked ->
                state.pick(state.picks.copy(priority = picked), spans(SpanKind.PRIORITY))
            }
        }
        Box {
            AppChip(options.target, { open(AddMenu.LIST) }, icon = AppIcons.Lists, set = resolved.listName != null)
            DropdownMenu(menu == AddMenu.LIST, onDismissRequest = close) {
                options.lists.forEach { name ->
                    DropdownMenuItem(text = { Text(name) }, onClick = {
                        state.pick(state.picks.copy(listName = name), spans(SpanKind.LIST))
                        close()
                    })
                }
            }
        }
    }
    if (menu == AddMenu.DATE) {
        DueDateSheet(
            title = stringResource(R.string.due_date_title),
            current = DueChoice(resolved.date, resolved.time, resolved.duration),
            today = today,
            onPick = { choice ->
                state.pick(
                    state.picks.copy(date = choice.date, time = choice.time, duration = choice.duration),
                    spans(*WHEN_KINDS.toTypedArray(), SpanKind.DURATION),
                )
            },
            onDismiss = close,
        )
    }
}

/** The Date chip: the date and time the task will get, typed or picked, with × to leave it undated. */
@Composable
private fun DateChip(resolved: ParseResult, today: LocalDate, onOpen: () -> Unit, onClear: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val label = dateChipLabel(
        resolved.date,
        resolved.time,
        today,
        LocalClockFormat.current,
        LocalResources.current,
        locale,
        resolved.duration,
    )
    AppChip(
        label = label ?: stringResource(R.string.add_option_date),
        onClick = onOpen,
        icon = AppIcons.Calendar,
        set = label != null,
        onClear = onClear.takeIf { label != null },
        clearLabel = stringResource(R.string.add_chip_clear_date),
    )
}

private enum class AddMenu { DATE, REPEAT, PRIORITY, LIST }

@Composable
private fun PriorityMenu(expanded: Boolean, onClose: () -> Unit, onPick: (Priority) -> Unit) {
    DropdownMenu(expanded, onDismissRequest = onClose) {
        listOf(Priority.P1, Priority.P2, Priority.P3, Priority.NONE).forEach { level ->
            val label = if (level == Priority.NONE) {
                stringResource(R.string.priority_none)
            } else {
                stringResource(R.string.priority_long, level.level)
            }
            DropdownMenuItem(
                text = { Text(label) },
                leadingIcon = { Icon(AppIcons.Flag, null, tint = priorityColor(level)) },
                onClick = {
                    onPick(level)
                    onClose()
                },
            )
        }
    }
}

private val WHEN_KINDS = setOf(SpanKind.DATE, SpanKind.TIME, SpanKind.DATE_TIME)

/**
 * [text] without the [drop] ranges, runs of spaces made one and the ends trimmed, plus where each old
 * character landed in the result (-1 for one that is gone).
 */
internal fun squeeze(text: String, drop: List<IntRange>): Pair<String, IntArray> {
    val out = StringBuilder()
    val moved = IntArray(text.length) { -1 }
    var afterSpace = true
    text.forEachIndexed { i, c ->
        when {
            drop.any { i in it } -> Unit

            c.isWhitespace() -> {
                if (!afterSpace) out.append(' ')
                afterSpace = true
            }

            else -> {
                moved[i] = out.length
                out.append(c)
                afterSpace = false
            }
        }
    }
    return out.toString().trimEnd() to moved
}

@Composable
private fun SendButton(onClick: () -> Unit) {
    val tokens = MaterialTheme.tokens
    Box(
        modifier = Modifier
            .padding(start = 10.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(tokens.accent)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = AppIcons.ArrowUp,
            contentDescription = stringResource(R.string.action_add),
            tint = tokens.onAccent,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Styles the recognised words; the text itself is unchanged, so offsets map one to one. */
private class SpanHighlight(private val spans: List<Span>, private val style: SpanStyle) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val painted = buildAnnotatedString {
            append(text)
            spans.filter { it.range.last < text.length }.forEach { addStyle(style, it.range.first, it.range.last + 1) }
        }
        return TransformedText(painted, OffsetMapping.Identity)
    }

    override fun equals(other: Any?): Boolean = other is SpanHighlight && other.spans == spans && other.style == style

    override fun hashCode(): Int = spans.hashCode() * 31 + style.hashCode()
}

/**
 * A quiet tint behind each recognised word, like a marker, drawn line by line so a wrapped one is tinted
 * on both. It is sized from the text rather than the line, from just above the capitals to just below
 * the descenders, so it sits on the word instead of filling the line like a block.
 */
private fun DrawScope.drawTokens(layout: TextLayoutResult, spans: List<Span>, color: Color, fontSize: Float) {
    val padX = TOKEN_PAD_X.toPx()
    val radius = CornerRadius(TOKEN_RADIUS.toPx())
    val text = layout.layoutInput.text.text
    spans.filter { it.range.last < text.length }.forEach { span ->
        tokenBoxes(layout, span.range).forEach { (box, baseline) ->
            val left = box.left - padX
            drawRoundRect(
                color,
                topLeft = Offset(left, baseline - fontSize * TOKEN_ABOVE),
                size = Size(box.right + padX - left, fontSize * (TOKEN_ABOVE + TOKEN_BELOW)),
                cornerRadius = radius,
            )
        }
    }
}

/**
 * The box [range] covers on each line it runs over, without the trailing space a wrap leaves, with that
 * line's baseline.
 */
private fun tokenBoxes(layout: TextLayoutResult, range: IntRange): List<Pair<Rect, Float>> {
    val first = layout.getLineForOffset(range.first)
    val last = layout.getLineForOffset(range.last)
    return (first..last).map { line ->
        val start = if (line == first) range.first else layout.getLineStart(line)
        val lineEnd = layout.getLineEnd(line, visibleEnd = true) - 1
        val end = if (line == last) range.last else lineEnd.coerceAtLeast(start)
        val a = layout.getBoundingBox(start)
        val b = layout.getBoundingBox(end)
        val box = Rect(
            minOf(a.left, b.left),
            layout.getLineTop(line),
            maxOf(a.right, b.right),
            layout.getLineBottom(line),
        )
        box to layout.getLineBaseline(line)
    }
}

private val TOKEN_PAD_X = 1.5.dp
private val TOKEN_RADIUS = 3.dp

/** How far a word's pill reaches above and below the baseline, in font sizes: capitals and descenders. */
private const val TOKEN_ABOVE = 0.92f
private const val TOKEN_BELOW = 0.3f

/**
 * Back while the add bar is open closes the bar and its keyboard, keeping the draft, and nothing else:
 * not the page under it, and never the app. Placed after the page's own back handling, so it wins.
 */
@Composable
fun QuickAddBack(state: QuickAddState) {
    val focus = LocalFocusManager.current
    BackHandler(enabled = state.open) {
        focus.clearFocus()
        state.close()
    }
}
