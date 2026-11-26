package com.aliraza.dailytodos.ui.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aliraza.dailytodos.R
import com.aliraza.dailytodos.core.model.Task
import com.aliraza.dailytodos.ui.components.AppIcons
import com.aliraza.dailytodos.ui.theme.body
import com.aliraza.dailytodos.ui.theme.groupLabel
import com.aliraza.dailytodos.ui.theme.meta
import com.aliraza.dailytodos.ui.theme.taskTitle
import com.aliraza.dailytodos.ui.theme.tokens
import kotlinx.coroutines.launch

/**
 * The Focus tab: the timer for whatever is being focused on. While a timer runs it shows that task;
 * otherwise the task picked here, or a field asking what to focus on, with today's tasks and matches
 * below. A title that matches no open task becomes one in the default list, undated, so every minute
 * still belongs to a task. [onComplete] ticks a task off from its timer.
 */
@Composable
fun FocusTab(viewModel: FocusViewModel, padding: PaddingValues, onComplete: (String) -> Unit) {
    val timer by viewModel.timer.collectAsStateWithLifecycle()
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = timer.taskId?.takeIf { timer.isActive } ?: picked
    if (shown == null) {
        FocusPicker(viewModel, padding) { picked = it }
    } else {
        FocusScreen(
            viewModel,
            shown,
            padding,
            onComplete = {
                picked = null
                onComplete(shown)
            },
            onGone = { picked = null },
            onChange = { picked = null }.takeIf { !timer.isActive },
        )
    }
}

/** "What are you focusing on?", with today's open tasks or the matches for what's typed. */
@Composable
private fun FocusPicker(viewModel: FocusViewModel, padding: PaddingValues, onPicked: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    // The field leaves with the picker, so the keyboard is closed by hand or it stays over the timer.
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val onPick = { id: String ->
        focus.clearFocus()
        keyboard?.hide()
        onPicked(id)
    }
    val found by remember(query) { viewModel.suggestions(query) }.collectAsStateWithLifecycle(emptyList())
    val typed = query.trim()
    val pickTyped = { if (typed.isNotEmpty()) scope.launch { onPick(viewModel.focusOn(typed)) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
        item(key = "field") { FocusField(query, { query = it }) { pickTyped() } }
        val exact = found.any { it.title.trim().equals(typed, ignoreCase = true) }
        if (typed.isNotEmpty() && !exact) {
            item(key = "create") { CreateRow(typed) { pickTyped() } }
        }
        if (found.isNotEmpty()) {
            item(
                key = "label",
            ) { Label(if (typed.isEmpty()) R.string.focus_pick_today else R.string.focus_pick_matches) }
        }
        items(found, key = { it.id }) { task -> SuggestionRow(task) { onPick(task.id) } }
        if (typed.isEmpty() && found.isEmpty()) item(key = "empty") { EmptyHint() }
    }
}

@Composable
private fun FocusField(value: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    val tokens = MaterialTheme.tokens
    val style = MaterialTheme.typography.taskTitle
    Row(
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth().heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp)).background(tokens.fill).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(AppIcons.Timer, null, tint = tokens.ink2, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(stringResource(R.string.focus_pick_hint), style = style, color = tokens.ink2)
            BasicTextField(
                value = value,
                onValueChange = { onChange(it.replace('\n', ' ')) },
                singleLine = true,
                textStyle = style.copy(color = tokens.ink),
                cursorBrush = SolidColor(tokens.accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { onDone() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** "Focus on “do nothing”": makes the task, undated in the default list, and opens its timer. */
@Composable
private fun CreateRow(title: String, onClick: () -> Unit) {
    val tokens = MaterialTheme.tokens
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(AppIcons.Add, null, tint = tokens.accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.focus_pick_create, title),
                style = MaterialTheme.typography.body,
                color = tokens.accent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(R.string.focus_pick_create_hint),
                style = MaterialTheme.typography.meta,
                color = tokens.ink2,
            )
        }
    }
}

@Composable
private fun Label(text: Int) {
    Text(
        stringResource(text).uppercase(),
        style = MaterialTheme.typography.groupLabel,
        color = MaterialTheme.tokens.ink2,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
private fun SuggestionRow(task: Task, onClick: () -> Unit) {
    val tokens = MaterialTheme.tokens
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(AppIcons.Play, null, tint = tokens.ink2, modifier = Modifier.size(16.dp))
            Text(
                task.title,
                style = MaterialTheme.typography.taskTitle,
                color = tokens.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Box(Modifier.padding(start = 50.dp).fillMaxWidth().height(1.dp).background(tokens.hairline))
    }
}

@Composable
private fun EmptyHint() {
    Text(
        stringResource(R.string.focus_pick_empty),
        style = MaterialTheme.typography.body,
        color = MaterialTheme.tokens.ink2,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
    )
}
