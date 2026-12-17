package com.drillcalc.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Dimens
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.NumberInput
import com.drillcalc.core.spec.SheetSpec
import com.drillcalc.core.spec.Tone
import kotlinx.coroutines.delay

// ------------------------------------------------------------------ motion & haptics

/** iOS-like spring used across the app. */
fun <T> bouncy() = spring<T>(dampingRatio = 0.78f, stiffness = 420f)

/** Press-to-shrink feedback (UIKit's "highlight" spring) with an optional haptic click. */
@Composable
fun Modifier.pressable(
    enabled: Boolean = true,
    scaleDown: Float = 0.965f,
    haptic: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) scaleDown else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "press",
    )
    val haptics = rememberHaptics()
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
            if (haptic) haptics.click()
            onClick()
        }
}

// ------------------------------------------------------------------ animated numbers

/**
 * Rolling-digit number: each character slides up when the value rises and down when it falls,
 * like the stock Calculator / Stocks apps.
 *
 * A digit that can roll is drawn in a layer of its own. A sheet with fifty results would hold three hundred such
 * layers, and the render thread walks every one of them for each scrolled frame (9 ms a frame on the test phone,
 * against the 8.3 ms a 120 Hz display allows). So the rolling digits exist only around a change: at rest the same
 * characters are plain text, laid out the same way, and they are swapped for the rolling ones as a new value arrives.
 */
@Composable
fun AnimatedNumber(
    value: Double?,
    decimals: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Theme.colors.label,
    text: String = fmt(value, decimals),
) {
    // What the characters show. It trails [text] by a frame when a value changes, so the digits have the old value
    // to roll away from; it always ends equal to [text].
    var shown by remember { mutableStateOf(text) }
    var rolling by remember { mutableStateOf(false) }
    var rising by remember { mutableStateOf(true) }
    var previous by remember { mutableStateOf(value) }
    LaunchedEffect(text) {
        if (text == shown) {
            // A change taken back within a frame left the digits rolling with nothing to roll to.
            if (rolling) {
                delay(ROLL_SETTLED_MS)
                rolling = false
            }
            return@LaunchedEffect
        }
        rising = (value ?: 0.0) >= (previous ?: 0.0)
        previous = value
        if (!rolling) {
            rolling = true
            withFrameNanos { }
        }
        shown = text
        delay(ROLL_SETTLED_MS)
        rolling = false
    }
    Row(modifier) {
        val chars = shown.toList()
        chars.forEachIndexed { i, ch ->
            key(chars.size - i) {
                if (!rolling) {
                    Text(ch.toString(), style = style, color = color, maxLines = 1)
                } else {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            val dir = if (rising) 1 else -1
                            (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 520f)) { h -> h * dir } + fadeIn())
                                .togetherWith(slideOutVertically(spring(dampingRatio = 0.8f, stiffness = 520f)) { h -> -h * dir } + fadeOut())
                                .using(SizeTransform(clip = false))
                        },
                        label = "digit",
                    ) { c -> Text(c.toString(), style = style, color = color, maxLines = 1) }
                }
            }
        }
    }
}

/** Long enough for a digit's spring to come to rest before its layer is given up. */
private const val ROLL_SETTLED_MS = 900L

// ------------------------------------------------------------------ grouped lists

class GroupScope {
    internal val rows = mutableListOf<Pair<Any?, @Composable () -> Unit>>()
    fun row(key: Any? = null, content: @Composable () -> Unit) {
        rows += key to content
    }
}

@Composable
fun InsetGroup(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    footerColor: Color? = null,
    content: GroupScope.() -> Unit,
) {
    val scope = GroupScope().apply(content)
    val c = Theme.colors
    Column(modifier.fillMaxWidth().padding(horizontal = Dimens.screenPadding)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Dimens.groupRadius))
                .background(c.card)
                .border(1.dp, c.separator, RoundedCornerShape(Dimens.groupRadius))
                .animateContentSize(spring(dampingRatio = 0.9f, stiffness = 500f)),
        ) {
            if (header != null) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (header == "Results" || header == SheetSpec.KEY_TITLE) {
                        Box(Modifier.size(8.dp).background(c.hiVis))
                    }
                    Text(header, style = AppType.title3, color = c.label)
                }
            }
            scope.rows.forEachIndexed { i, (k, row) ->
                key(k ?: i) {
                    if (i > 0) Hairline(Modifier.padding(start = 16.dp))
                    row()
                }
            }
        }
        if (footer != null) {
            Text(
                footer,
                style = AppType.footnote,
                color = footerColor ?: c.secondaryLabel,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp),
            )
        }
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(0.5.dp).background(Theme.colors.separator))
}

@Composable
private fun RowLabel(label: String, sub: String?, linked: Boolean, modifier: Modifier = Modifier) {
    val c = Theme.colors
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = AppType.body, color = c.label, modifier = Modifier.weight(1f, fill = false))
            if (linked) {
                Spacer(Modifier.width(5.dp))
                Icon(Icons.Rounded.Link, contentDescription = "Well data", tint = c.tertiaryLabel, modifier = Modifier.size(15.dp))
            }
        }
        if (sub != null) Text(sub, style = AppType.footnote, color = c.secondaryLabel)
    }
}

// ------------------------------------------------------------------ number entry

/**
 * Enter on a hardware keyboard ends editing and goes no further. Unhandled, the key reaches the next focusable
 * control, which is the Back button, and the calculator closes.
 */
@Composable
fun Modifier.doneOnEnter(): Modifier {
    val focusManager = LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        if (event.key != Key.Enter && event.key != Key.NumPadEnter) return@onPreviewKeyEvent false
        if (event.type == KeyEventType.KeyUp) focusManager.clearFocus()
        true
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.revealField(focused: Boolean): Modifier {
    val request = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) {
            withFrameNanos { }
            request.bringIntoView()
        }
    }
    return bringIntoViewRequester(request)
}

@Composable
fun Modifier.inputBox(focused: Boolean, invalid: Boolean = false): Modifier {
    val c = Theme.colors
    val shape = RoundedCornerShape(6.dp)
    val border by animateColorAsState(
        when {
            invalid -> c.red
            focused -> c.action
            else -> c.separator
        },
        label = "inputBorder",
    )
    return this
        .heightIn(min = Dimens.rowMinHeight)
        .clip(shape)
        .background(if (invalid) c.dangerBg else c.cardRaised)
        .border(1.5.dp, border, shape)
        .padding(horizontal = 10.dp, vertical = 6.dp)
}

/** Width of an input box that hugs its text: the text as measured, room for the caret, and the box padding. */
@Composable
fun inputWidth(text: String, style: TextStyle, max: Dp = 180.dp): Dp {
    val measurer = rememberTextMeasurer()
    val px = remember(text, style) { measurer.measure(text.ifEmpty { "0" }, style, maxLines = 1).size.width }
    val dp = with(LocalDensity.current) { px.toDp() }
    return (dp.coerceAtLeast(22.dp) + 26.dp).coerceAtMost(max)
}

/**
 * A numeric input. Shows the value with thousands separators; on focus it switches to the raw
 * number with everything selected, so typing replaces it. Lets the user type freely ("12.", "").
 */
@Composable
fun NumberField(
    value: Double,
    onValueChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = AppType.numberBody,
    integer: Boolean = false,
    textAlign: TextAlign = TextAlign.End,
    focusRequester: FocusRequester = remember { FocusRequester() },
) = OptionalNumberField(value, { v -> if (v != null) onValueChange(v) }, modifier, style, integer, textAlign, focusRequester, clearable = false)

/**
 * [NumberField] for a cell that may be empty: null shows an empty box, and clearing the text reports
 * null when [clearable]. [signed] allows a leading minus.
 */
@Composable
fun OptionalNumberField(
    value: Double?,
    onValueChange: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = AppType.numberBody,
    integer: Boolean = false,
    textAlign: TextAlign = TextAlign.End,
    focusRequester: FocusRequester = remember { FocusRequester() },
    clearable: Boolean = true,
    signed: Boolean = false,
    unit: String? = null,
    positive: Boolean = false,
    nextFocus: FocusRequester? = null,
) {
    val c = Theme.colors
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(TextFieldValue("")) }
    val focusManager = LocalFocusManager.current
    fun selectAll() {
        val raw = value?.let { fmtInput(it) } ?: ""
        editing = TextFieldValue(raw, TextRange(0, raw.length))
    }
    // The tap that focuses the field also places a caret; select everything again once that has settled.
    LaunchedEffect(focused) { if (focused) selectAll() }
    val shown = if (focused) editing else TextFieldValue(value?.let { fmtInputGrouped(it) } ?: "")
    val textStyle = style.copy(color = c.label, textAlign = textAlign)
    val invalid = positive && focused && shown.text.isNotEmpty() && (shown.text.toDoubleOrNull() ?: 0.0) <= 0.0
    fun typed(next: TextFieldValue) {
        if (focused) {
            val t = NumberInput.edit(editing.text, next.text, integer, signed || positive)
            val changed = t != editing.text
            editing = when {
                t == next.text -> next
                changed -> TextFieldValue(t, TextRange(t.length))
                else -> editing            // an ignored key leaves the text and the caret where they were
            }
            if (changed) {
                val number = t.toDoubleOrNull()?.takeIf { it.isFinite() }
                if (number != null && (!positive || number > 0.0)) onValueChange(number)
                else if (clearable && !positive) onValueChange(null)
            }
        }
    }
    // The iPhone's number pad has no minus and no Done; its bar [NumberKeyBar] sends them here. Null elsewhere.
    val keyBar = LocalNumberKeyBar.current
    val owner = remember { Any() }
    val latestTyped by rememberUpdatedState(::typed)
    fun negate() {
        val t = editing.text
        val flipped = if (t.startsWith("-")) t.drop(1) else "-$t"
        latestTyped(TextFieldValue(flipped, TextRange(flipped.length)))
    }
    DisposableEffect(owner, keyBar) { onDispose { keyBar?.detach(owner) } }
    BasicTextField(
        value = shown,
        onValueChange = ::typed,
        modifier = modifier
            .width(inputWidth(shown.text, textStyle))
            .doneOnEnter()
            .revealField(focused)
            .focusRequester(focusRequester)
            .onFocusChanged {
                // Switch to the raw number in the same pass that takes focus, so no key event sees grouped text.
                if (it.isFocused && !focused) selectAll()
                focused = it.isFocused
                if (it.isFocused) {
                    keyBar?.attach(owner, if (signed) ::negate else null, nextFocus)
                } else keyBar?.detach(owner)
            },
        textStyle = textStyle,
        singleLine = true,
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (integer) KeyboardType.Number else KeyboardType.Decimal,
            imeAction = if (nextFocus == null) ImeAction.Done else ImeAction.Next,
        ),
        keyboardActions = KeyboardActions(
            onNext = { nextFocus?.requestFocus() },
            onDone = { focusManager.clearFocus() },
        ),
        decorationBox = { inner ->
            Column {
                Row(
                    Modifier.fillMaxWidth().inputBox(focused, invalid),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f), contentAlignment = if (textAlign == TextAlign.Start) Alignment.CenterStart else Alignment.CenterEnd) { inner() }
                    if (!unit.isNullOrBlank()) {
                        Text(unit, style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                if (invalid) {
                    Text("Enter a size greater than zero. The last valid value is still in use.", style = AppType.footnote, color = c.red)
                }
            }
        },
    )
}

@Composable
private fun FieldRow(
    label: String,
    sub: String?,
    linked: Boolean,
    focusRequester: FocusRequester? = null,
    content: @Composable (FocusRequester) -> Unit,
) {
    val focus = focusRequester ?: remember { FocusRequester() }
    val row = if (focusRequester != null) {
        var hasFocus by remember { mutableStateOf(false) }
        Modifier.onFocusChanged { hasFocus = it.hasFocus }.revealField(hasFocus)
    } else Modifier
    Column(
        row.fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { focus.requestFocus() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RowLabel(label, sub, linked)
        content(focus)
    }
}

@Composable
fun NumberRow(
    label: String,
    value: Double,
    onValueChange: (Double) -> Unit,
    unit: String? = null,
    sub: String? = null,
    integer: Boolean = false,
    linked: Boolean = false,
    positive: Boolean = false,
) = FieldRow(label, sub, linked) { focus ->
    OptionalNumberField(
        value, { v -> if (v != null) onValueChange(v) }, Modifier.fillMaxWidth(),
        integer = integer, focusRequester = focus, clearable = false, unit = unit, positive = positive,
    )
}

@Composable
fun OptionalNumberRow(
    label: String,
    value: Double?,
    onValueChange: (Double?) -> Unit,
    unit: String? = null,
    sub: String? = null,
    linked: Boolean = false,
    positive: Boolean = false,
    focusRequester: FocusRequester? = null,
    nextFocus: FocusRequester? = null,
) = FieldRow(label, sub, linked, focusRequester) { focus ->
    OptionalNumberField(
        value, onValueChange, Modifier.fillMaxWidth(),
        focusRequester = focus, signed = true, unit = unit, positive = positive, nextFocus = nextFocus,
    )
}

/** A read-only result row with a rolling number. */
@Composable
fun ValueRow(
    label: String,
    value: Double?,
    decimals: Int,
    unit: String? = null,
    sub: String? = null,
    emphasis: Boolean = false,
    valueColor: Color? = null,
    text: String = fmt(value, decimals),
    tone: Tone? = null,
) {
    val c = Theme.colors
    val toned = tone?.let { toneColors(it) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.rowMinHeight)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowLabel(label, sub, false, Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        // A toned result sits on a highlight of its own colour, number and unit together.
        Row(if (toned != null) Modifier.toneHighlight(toned.highlight) else Modifier, verticalAlignment = Alignment.CenterVertically) {
            AnimatedNumber(
                value = value,
                decimals = decimals,
                text = text,
                style = if (emphasis || toned != null) AppType.numberHeadline else AppType.numberBody,
                color = toned?.ink ?: valueColor ?: c.label,
            )
            if (unit != null && text != DASH) {
                Text(unit, style = AppType.body, color = toned?.ink ?: c.secondaryLabel, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

/** A row with a plain-text value (names, statuses). */
@Composable
fun TextRow(label: String, value: String, sub: String? = null, valueColor: Color? = null, onClick: (() -> Unit)? = null) {
    val c = Theme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = Dimens.rowMinHeight)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowLabel(label, sub, false, Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Text(value, style = AppType.body, color = valueColor ?: c.secondaryLabel, textAlign = TextAlign.End)
    }
}

/** A text input on its own (table cells): the same box as a number input, sized to its text. */
@Composable
fun TextBox(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, maxLength: Int = 40, placeholder: String = "") {
    val c = Theme.colors
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val style = AppType.numberBody.copy(color = c.label, fontWeight = FontWeight.Medium)
    var editing by remember { mutableStateOf(TextFieldValue(value)) }
    LaunchedEffect(focused) {
        if (focused) editing = TextFieldValue(value, TextRange(0, value.length))
    }
    BasicTextField(
        value = if (focused && editing.text == value) editing else TextFieldValue(value),
        onValueChange = { next ->
            val clipped = if (next.text.length <= maxLength) next else next.copy(text = next.text.take(maxLength))
            editing = clipped
            if (clipped.text != value) onValueChange(clipped.text)
        },
        modifier = modifier
            .width(inputWidth(value.ifEmpty { placeholder }, style, max = 220.dp))
            .doneOnEnter()
            .revealField(focused)
            .onFocusChanged {
                if (it.isFocused && !focused) editing = TextFieldValue(value, TextRange(0, value.length))
                focused = it.isFocused
            },
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().inputBox(focused), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = style, color = c.secondaryLabel, maxLines = 1)
                inner()
            }
        },
    )
}

/** Free-text entry row (e.g. casing grade). */
@Composable
fun TextFieldRow(label: String, value: String, onValueChange: (String) -> Unit, maxLength: Int = 16) =
    FieldRow(label, null, false) { focus ->
        TextBox(value, onValueChange, Modifier.fillMaxWidth().focusRequester(focus), maxLength)
    }

// ------------------------------------------------------------------ controls

@Composable
fun SegmentedControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val haptics = rememberHaptics()
    BoxWithConstraints(
        modifier
            .height(54.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(c.fill)
            .border(1.dp, c.separator, RoundedCornerShape(8.dp))
            .padding(3.dp),
    ) {
        val segment = maxWidth / options.size.coerceAtLeast(1)
        val x by animateDpAsState(segment * selected.coerceIn(0, options.lastIndex.coerceAtLeast(0)), bouncy(), label = "seg")
        Box(
            Modifier
                .offset(x = x)
                .width(segment)
                .fillMaxHeight()
                .background(c.hiVis, RoundedCornerShape(6.dp)),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, label ->
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (i != selected) {
                                haptics.tick()
                                onSelect(i)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = AppType.control.copy(fontSize = 15.sp),
                        color = if (i == selected) c.onAccent else c.secondaryLabel,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun SegmentRow(label: String?, options: List<String>, selected: Int, onSelect: (Int) -> Unit, sub: String? = null, linked: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        if (label != null) {
            RowLabel(label, sub, linked)
            Spacer(Modifier.height(9.dp))
        }
        SegmentedControl(options, selected, onSelect, Modifier.fillMaxWidth())
    }
}

/** UISwitch. */
@Composable
fun IosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val c = Theme.colors
    val haptics = rememberHaptics()
    val track by animateColorAsState(
        if (checked) c.green else c.separator, label = "track",
    )
    val knob by animateDpAsState(if (checked) 20.dp else 0.dp, spring(dampingRatio = 0.68f, stiffness = 650f), label = "knob")
    Box(
        Modifier
            .size(51.dp, 48.dp)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                haptics.tick()
                onCheckedChange(!checked)
            }
            .padding(vertical = 8.5.dp)
            .clip(CircleShape)
            .background(track)
            .padding(2.dp),
    ) {
        Box(Modifier.offset(x = knob).size(27.dp).background(Color.White, CircleShape))
    }
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, sub: String? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.rowMinHeight).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowLabel(label, sub, false, Modifier.weight(1f))
        IosSwitch(checked, onCheckedChange)
    }
}

/** UIStepper. */
@Composable
fun Stepper(value: Int, onValueChange: (Int) -> Unit, min: Int, max: Int) {
    val c = Theme.colors
    val haptics = rememberHaptics()
    Row(
        Modifier.height(48.dp).clip(RoundedCornerShape(8.dp)).background(c.fill),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepperHalf(Icons.Rounded.Remove, value > min) { haptics.tick(); onValueChange(value - 1) }
        Box(Modifier.width(0.5.dp).height(18.dp).background(c.separator))
        StepperHalf(Icons.Rounded.Add, value < max) { haptics.tick(); onValueChange(value + 1) }
    }
}

@Composable
private fun StepperHalf(icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val c = Theme.colors
    Box(
        Modifier.width(48.dp).fillMaxHeight().clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, if (icon == Icons.Rounded.Add) "Increase" else "Decrease", tint = if (enabled) c.label else c.tertiaryLabel, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun StepperRow(label: String, value: Int, onValueChange: (Int) -> Unit, min: Int, max: Int, sub: String? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.rowMinHeight).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowLabel(label, sub, false, Modifier.weight(1f))
        AnimatedNumber(value.toDouble(), 0, AppType.numberHeadline)
        Spacer(Modifier.width(12.dp))
        Stepper(value, onValueChange, min, max)
    }
}

/** iOS pull-down menu button: current choice + chevrons. */
@Composable
fun <T> MenuRow(label: String, options: List<T>, selected: T, display: (T) -> String, onSelect: (T) -> Unit, sub: String? = null) {
    val c = Theme.colors
    var open by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = true }
                .heightIn(min = Dimens.rowMinHeight)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowLabel(label, sub, false, Modifier.weight(1f))
            Text(display(selected), style = AppType.control, color = c.accent)
            Icon(Icons.Rounded.UnfoldMore, null, tint = c.tertiaryLabel, modifier = Modifier.padding(start = 2.dp).size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(c.cardRaised)) {
            options.forEach { o ->
                DropdownMenuItem(
                    text = {
                        Text(
                            display(o), style = AppType.body,
                            color = if (o == selected) c.accent else c.label,
                            fontWeight = if (o == selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = { haptics.tick(); onSelect(o); open = false },
                )
            }
        }
    }
}

// ------------------------------------------------------------------ status & hero

/** The colours of a toned result: [ink] for its text and [highlight] behind it. */
class ToneColors(val ink: Color, val highlight: Color)

/**
 * Green for good, amber for a warning, red for bad. On a light card the text is a darker shade of the colour so it
 * stays readable on its own highlight, the way a spreadsheet's good and bad cells are.
 */
@Composable
fun toneColors(tone: Tone): ToneColors {
    val c = Theme.colors
    return when (tone) {
        Tone.GOOD -> ToneColors(c.green, c.green.copy(alpha = 0.10f))
        Tone.WARN -> ToneColors(c.orange, c.warnBg)
        Tone.BAD -> ToneColors(c.red, c.dangerBg)
    }
}

/** The highlight behind a toned result. */
fun Modifier.toneHighlight(color: Color): Modifier =
    clip(RoundedCornerShape(8.dp)).background(color).padding(horizontal = 9.dp, vertical = 3.dp)

enum class Status { OK, WARN, BAD }

@Composable
fun statusColor(s: Status): Color = when (s) {
    Status.OK -> Theme.colors.green
    Status.WARN -> Theme.colors.orange
    Status.BAD -> Theme.colors.red
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    val c = Theme.colors
    Text(
        text, style = AppType.body, color = c.secondaryLabel,
        modifier = modifier.fillMaxWidth().drawBehind {
            val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
            drawRoundRect(c.separator, cornerRadius = CornerRadius(Dimens.groupRadius.toPx()), style = Stroke(1.dp.toPx(), pathEffect = dash))
        }.padding(14.dp),
    )
}

@Composable
fun WarningBox(text: String, stop: Boolean = false, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val ink = if (stop) c.red else c.orange
    val bg = if (stop) c.dangerBg else c.warnBg
    val shape = RoundedCornerShape(Dimens.groupRadius)
    Row(
        modifier.fillMaxWidth().background(bg, shape)
            .border(1.dp, if (stop) c.dangerLine else c.warnLine, shape).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(20.dp).background(ink, CircleShape), contentAlignment = Alignment.Center) {
            Text("!", style = AppType.control.copy(fontWeight = FontWeight.Bold), color = bg)
        }
        Text(text, style = AppType.body, color = ink, modifier = Modifier.weight(1f))
    }
}

@Composable
fun StatusRow(text: String, status: Status, sub: String? = null) {
    if (status != Status.OK) {
        WarningBox(listOfNotNull(text, sub).joinToString("\n"), stop = status == Status.BAD)
        return
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.rowMinHeight).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CheckCircle, null, tint = Theme.colors.green, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        RowLabel(text, sub, false, Modifier.weight(1f))
    }
}

/** Rounded card with the same look as a grouped section, for custom content. */
@Composable
fun Card(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.screenPadding)
            .clip(RoundedCornerShape(Dimens.groupRadius))
            .background(Theme.colors.card)
            .border(1.dp, Theme.colors.separator, RoundedCornerShape(Dimens.groupRadius))
            .padding(padding),
        content = content,
    )
}

internal fun Modifier.fitNumber() = layout { measurable, constraints ->
    val number = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val width = constraints.constrainWidth(number.width)
    layout(width, number.height) {
        if (number.width <= width) {
            number.place(0, 0)
        } else {
            val scale = width.toFloat() / number.width
            number.placeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0.5f)
                scaleX = scale
                scaleY = scale
            }
        }
    }
}

/** The big headline number at the top of a calculator. */
@Composable
fun HeroNumber(
    label: String,
    value: Double?,
    decimals: Int,
    unit: String,
    tint: Color,
    modifier: Modifier = Modifier,
    caption: String? = null,
    text: String = fmt(value, decimals),
    style: TextStyle = AppType.numberHero,
    centered: Boolean = false,
    valueColor: Color? = null,
) {
    val c = Theme.colors
    Column(
        modifier.fillMaxWidth().background(c.keyBg, RoundedCornerShape(Dimens.tileRadius)).padding(12.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).background(tint, CircleShape))
            Text(label, style = AppType.footnote, color = c.keyLabel)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            AnimatedNumber(value, decimals, style, Modifier.weight(1f, fill = false).fitNumber(), color = valueColor ?: c.keyText, text = text)
            if (text != DASH && unit.isNotEmpty()) {
                Text(unit, style = AppType.footnote, color = c.keyLabel, modifier = Modifier.padding(start = 6.dp, bottom = 3.dp))
            }
        }
        if (caption != null) Text(caption, style = AppType.footnote, color = c.keyLabel)
    }
}

/** Small capsule label. */
@Composable
fun Pill(text: String, tint: Color, modifier: Modifier = Modifier, filled: Boolean = false) {
    Text(
        text,
        style = AppType.caption2.copy(fontWeight = FontWeight.Bold),
        color = if (filled) Color.White else tint,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) tint else tint.copy(alpha = 0.15f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

@Composable
fun StatTile(label: String, value: Double?, decimals: Int, unit: String, modifier: Modifier = Modifier, tint: Color? = null, text: String = fmt(value, decimals)) {
    val c = Theme.colors
    Column(
        modifier.clearAndSetSemantics {
            contentDescription = if (text == DASH || unit.isEmpty()) "$label, $text" else "$label, $text $unit"
        }.padding(3.dp).background(c.keyBg, RoundedCornerShape(Dimens.tileRadius)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = AppType.caption, color = c.keyLabel)
        AnimatedNumber(value, decimals, AppType.numberTile, Modifier.fitNumber(), color = tint ?: c.keyText, text = text)
        if (text != DASH && unit.isNotEmpty()) Text(unit, style = AppType.footnote, color = c.keyLabel)
    }
}
