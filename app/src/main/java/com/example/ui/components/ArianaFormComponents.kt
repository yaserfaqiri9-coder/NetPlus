package com.example.ui.components

import com.example.ui.theme.JahanStyle
import com.example.ui.screens.skySurface
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.Currency
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaSpacing
import com.example.ui.theme.ArianaTypography

@Composable
fun SegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scroll = options.size > 4 || options.any { it.length > 10 }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if(scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Surface(
                modifier = Modifier
                    .then(if(!scroll) Modifier.weight(1f) else Modifier)
                    .heightIn(min = 42.dp)
                    .clip(JahanStyle.ControlShape)
                    .clickable { onSelect(index) }
                    .testTag("segment_$index"),
                shape = JahanStyle.ControlShape,
                color = if (selected) ArianaColors.PrimaryBlue else ArianaColors.Surface,
                border = if (selected) null else BorderStroke(1.dp, ArianaColors.Border)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = ArianaTypography.BodyMedium.copy(
                            color = if (selected) Color.White else ArianaColors.TextSecondary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp
                        ), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    testTag: String = ""
) {
    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        shape = JahanStyle.ControlShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContainerColor = ArianaColors.SurfaceMuted,
            disabledContentColor = ArianaColors.TextSecondary
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ArianaSpacing.PrimaryButtonHeight)
            .then(if (enabled && !isLoading) Modifier.skySurface() else Modifier)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = ArianaColors.PrimaryBlue,
                strokeWidth = 2.dp,
                modifier = Modifier.size(22.dp).semantics { contentDescription = text }
            )
        } else {
            Text(
                text = text,
                textAlign = TextAlign.Center,
                style = ArianaTypography.BodyMedium.copy(
                    color = if (enabled) Color.White else ArianaColors.TextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            )
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = ArianaColors.PrimaryBlue
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = JahanStyle.ControlShape,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = tint),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ArianaSpacing.PrimaryButtonHeight)
    ) {
        Text(
            text = text,
            textAlign = TextAlign.Center,
            style = ArianaTypography.BodyMedium.copy(
                color = if (enabled) tint else ArianaColors.TextMuted,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        )
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun AppTextField(value: String, onValueChange: (String) -> Unit, label: String, placeholder: String = "",
    leadingIcon: ImageVector? = null, isPassword: Boolean = false, keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true, errorText: String? = null, modifier: Modifier = Modifier, testTag: String = "") {
    var passwordVisible by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val reveal = remember { BringIntoViewRequester() }
    val keyboard = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)
    LaunchedEffect(focused, keyboard) {
        if (focused && keyboard > 0) {
            androidx.compose.runtime.withFrameNanos { }
            reveal.bringIntoView()
        }
    }
    val numeric = keyboardType in listOf(KeyboardType.Phone,KeyboardType.Number,KeyboardType.Decimal,KeyboardType.Email)
    Column(modifier.fillMaxWidth().bringIntoViewRequester(reveal)) {
        if(label.isNotBlank()) Text(label, style = ArianaTypography.BodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFF36465B)),
            modifier = Modifier.padding(start = 2.dp, bottom = 4.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = { onValueChange(if(numeric && keyboardType != KeyboardType.Email) com.example.domain.model.AfghanPhoneUtils.toAsciiDigits(it) else it) }, singleLine = singleLine,
            textStyle = ArianaTypography.Body.copy(
                textDirection = if(numeric || keyboardType == KeyboardType.NumberPassword) androidx.compose.ui.text.style.TextDirection.Ltr else androidx.compose.ui.text.style.TextDirection.Content,
                textAlign = if(numeric || keyboardType == KeyboardType.NumberPassword) TextAlign.Right else TextAlign.Start),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            visualTransformation = if(isPassword && !passwordVisible) PasswordVisualTransformation() else VisualTransformation.None,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(ArianaColors.PrimaryBlue),
            interactionSource = interactionSource,
            modifier = Modifier.fillMaxWidth().semantics { if (label.isNotBlank()) contentDescription = label }.then(if(testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
            decorationBox = { inner ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(JahanStyle.ControlShape)
                    .background(if (focused) ArianaColors.Surface else ArianaColors.SurfaceSubtle)
                    .then(Modifier.border(if(focused) 2.dp else 1.dp, if(errorText != null) ArianaColors.Error else if(focused) ArianaColors.PrimaryBlue else ArianaColors.Border, JahanStyle.ControlShape))
                    .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if(leadingIcon != null) { Icon(leadingIcon, null, tint = ArianaColors.TextSecondary, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
                    Box(Modifier.weight(1f)) {
                        if(value.isEmpty()) Text(placeholder,style = ArianaTypography.Body.copy(fontSize = 13.sp,color = Color(0xFF627489)))
                        inner()
                    }
                    if(isPassword) IconButton(onClick = { passwordVisible = !passwordVisible },modifier = Modifier.size(24.dp)) {
                        Icon(if(passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            if(passwordVisible) "مخفی کردن رمز" else "نمایش رمز",modifier = Modifier.size(20.dp))
                    }
                }
            })
        if(errorText != null) Text(errorText,style = ArianaTypography.Caption.copy(color = ArianaColors.Error),modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun AmountInput(
    value: String,
    onValueChange: (String) -> Unit,
    currency: Currency,
    label: String = "مبلغ",
    modifier: Modifier = Modifier
) {
    AppTextField(
        value = value,
        onValueChange = { raw ->
            val filtered = raw.replace('٫', '.')
            onValueChange(filtered)
        },
        label = "$label (${currency.persianName})",
        placeholder = when (currency) {
            Currency.AFN -> "مثال: 1000"
            Currency.USD -> "مثال: 10"
            Currency.TOMAN -> "مثال: 3000000"
        },
        leadingIcon = Icons.Outlined.Payments,
        keyboardType = if (currency == Currency.USD) KeyboardType.Decimal else KeyboardType.Number,
        modifier = modifier,
        testTag = "amount_input"
    )
}

@Composable
fun CurrencySelector(
    selectedCurrency: Currency?,
    onSelect: (Currency) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Currency.entries.forEach { currency ->
            val selected = currency == selectedCurrency
            val exampleText = when (currency) {
                Currency.AFN -> "مثال موجودی: 1,000 افغانی"
                Currency.USD -> "مثال موجودی: 10 دالر"
                Currency.TOMAN -> "مثال موجودی: 3,000,000 تومان"
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(JahanStyle.CardShape)
                    .clickable { onSelect(currency) }
                    .testTag("currency_option_${currency.code}"),
                shape = JahanStyle.CardShape,
                color = if (selected) ArianaColors.PrimaryBlueSoft else ArianaColors.Surface,
                border = BorderStroke(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) ArianaColors.PrimaryBlue else ArianaColors.Border
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "${currency.persianName} — ${currency.code}",
                            style = ArianaTypography.CardTitle.copy(
                                color = if (selected) ArianaColors.PrimaryDarkBlue else ArianaColors.TextPrimary
                            )
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = exampleText,
                            style = ArianaTypography.Secondary
                        )
                    }
                    RadioButton(
                        selected = selected,
                        onClick = { onSelect(currency) },
                        colors = RadioButtonDefaults.colors(selectedColor = ArianaColors.PrimaryBlue)
                    )
                }
            }
        }
    }
}

@Composable
fun ConfirmationDialog(title: String, message: String, confirmText: String = "تأیید", dismissText: String = "انصراف",
    isDestructive: Boolean = false, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ReferenceDialog(title, onDismiss, actions = {
        Button(onClick = onConfirm, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = JahanStyle.ControlShape,
            colors = ButtonDefaults.buttonColors(containerColor = if(isDestructive) ArianaColors.Error else ArianaColors.PrimaryBlue)) { Text(confirmText) }
        TextButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = JahanStyle.ControlShape, colors = ButtonDefaults.textButtonColors(containerColor = Color(0xFFF2F5F9))) { Text(dismissText) }
    }) { Text(message, style = ArianaTypography.Body.copy(color = Color(0xFF43556A), lineHeight = 25.9.sp)) }
}

@Composable
fun LoadingState(message: String = "در حال بارگذاری...", modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(color = ArianaColors.PrimaryBlue)
        Spacer(Modifier.height(12.dp))
        Text(text = message, style = ArianaTypography.Secondary, textAlign = TextAlign.Center)
    }
}

@Composable
fun EmptyState(
    title: String,
    subtitle: String,
    icon: ImageVector = Icons.Outlined.Inbox,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = JahanStyle.CardShape,
        color = ArianaColors.Surface,
        border = BorderStroke(1.dp, ArianaColors.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ArianaColors.PrimaryBlueSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = ArianaColors.PrimaryBlue,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(text = title, style = ArianaTypography.CardTitle, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(text = subtitle, style = ArianaTypography.Secondary, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun ErrorState(
    message: String,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = JahanStyle.CardShape,
        color = ArianaColors.ErrorSoft,
        border = BorderStroke(1.dp, ArianaColors.Error.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = "خطا", tint = ArianaColors.Error)
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = ArianaTypography.BodyMedium.copy(color = ArianaColors.Error),
                textAlign = TextAlign.Center
            )
            if (onRetry != null) {
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onRetry) {
                    Text("تلاش مجدد", style = ArianaTypography.BodyMedium.copy(color = ArianaColors.PrimaryBlue, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
fun AdminStatCard(
    title: String,
    value: String,
    icon: ImageVector,
    accentColor: Color = ArianaColors.PrimaryBlue,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .shadow(4.dp, JahanStyle.CardShape, ambientColor = ArianaColors.ShadowColor.copy(alpha = 0.05f))
            .clip(JahanStyle.CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = JahanStyle.CardShape,
        color = ArianaColors.Surface,
        border = BorderStroke(1.dp, ArianaColors.Border.copy(alpha = 0.8f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accentColor, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = value,
                style = ArianaTypography.ScreenTitle.copy(fontSize = 19.sp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = title,
                style = ArianaTypography.Secondary
            )
        }
    }
}

/**
 * Uses zero-permission Android Photo Picker (Google Play policy compliant).
 */
@Composable
fun ReceiptAttachmentPicker(
    selectedUri: String?,
    onUriSelected: (String?) -> Unit,
    modifier: Modifier = Modifier,
    subjectLabel: String = "رسید"
) {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) onUriSelected(uri.toString())
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        shape = RoundedCornerShape(16.dp),
        color = ArianaColors.SurfaceSubtle,
        border = BorderStroke(1.dp, ArianaColors.Border)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(JahanStyle.ControlShape)
                        .background(ArianaColors.PrimaryBlueSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selectedUri != null) Icons.Outlined.CheckCircle else Icons.Outlined.AddPhotoAlternate,
                        contentDescription = "انتخاب تصویر $subjectLabel",
                        tint = if (selectedUri != null) ArianaColors.Success else ArianaColors.PrimaryBlue
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = if (selectedUri != null) "تصویر $subjectLabel انتخاب شد" else "پیوست تصویر $subjectLabel (اختیاری)",
                        style = ArianaTypography.BodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = if (selectedUri != null) "برای تغییر تصویر لمس کنید" else "انتخاب امن بدون نیاز به دسترسی حافظه",
                        style = ArianaTypography.Caption
                    )
                }
            }
            if (selectedUri != null) {
                IconButton(onClick = { onUriSelected(null) }) {
                    Icon(Icons.Outlined.Close, contentDescription = "حذف تصویر $subjectLabel", tint = ArianaColors.TextSecondary)
                }
            }
        }
    }
}
