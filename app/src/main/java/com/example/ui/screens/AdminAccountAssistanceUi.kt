package com.example.ui.screens

import com.example.ui.theme.JahanStyle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.example.data.remote.*
import com.example.domain.model.AfghanPhoneUtils
import com.example.domain.model.Currency
import com.example.ui.theme.ArianaColors
import com.example.ui.theme.ArianaTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ManagerIssuance {
    INVITATION, RECOVERY
}

@Composable
internal fun AdminAccountAssistanceDialog(
    operator: AssistanceOperator,
    onClose: () -> Unit,
    unlockOnly: Boolean = false,
) {
    var mfa by remember { mutableStateOf<AssistanceMfaStatus?>(null) }
    var selectedFactor by remember { mutableStateOf<AssistanceFactor?>(null) }
    var setup by remember { mutableStateOf<AssistanceMfaEnrollment?>(null) }
    var queue by remember { mutableStateOf<AssistanceQueue?>(null) }
    var selected by remember { mutableStateOf<AssistanceRequest?>(null) }
    var managerIssuance by remember { mutableStateOf<ManagerIssuance?>(null) }
    var managerIssuedCode by remember { mutableStateOf(false) }
    var approval by remember { mutableStateOf(false) }
    var identityChecked by remember { mutableStateOf(false) }
    var activation by remember { mutableStateOf<AssistanceActivation?>(null) }
    var otp by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun refresh() {
        val status = operator.mfaStatus()
        mfa = status
        selectedFactor = status.factors.firstOrNull()
        queue = if (status.verified && !unlockOnly) operator.list() else null
    }

    fun runAction(failure: String, work: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        feedback = null
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = failure
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(operator) {
        runAction("درخواست‌ها در دسترس نیستند. اتصال را بررسی و دوباره تلاش کنید.") { refresh() }
    }

    LaunchedEffect(activation) {
        val item = activation ?: return@LaunchedEffect
        delay(item.expiresInSeconds * 1_000L)
        activation = null
        error = if (managerIssuedCode) {
            "مهلت این کد تمام شد. پس از بررسی شماره، می‌توانید کد تازه صادر کنید."
        } else {
            "مهلت این کد تمام شد. مشتری باید درخواست تازه ثبت کند."
        }
        managerIssuedCode = false
    }

    // remember (not rememberSaveable): the TOTP secret, OTP and activation code
    // are not written to saved state, the clipboard, or logs. Secure dialog
    // windows also block screenshots/recording of those values.
    Dialog(
        onDismissRequest = { if (!busy) onClose() },
        properties = DialogProperties(
            dismissOnClickOutside = false,
            securePolicy = SecureFlagPolicy.SecureOn,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = ArianaColors.Background
        ) {
            Column(
                modifier = Modifier.systemBarsPadding().imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (unlockOnly) "ورود امن مدیر" else "درخواست‌های حساب",
                        style = ArianaTypography.ScreenTitle, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose, enabled = !busy) { Text(if (unlockOnly) "خروج از حساب" else "بستن") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = ArianaColors.Error, style = ArianaTypography.Secondary) }
                feedback?.let { Text(it, color = ArianaColors.PrimaryBlue, style = ArianaTypography.Secondary) }

                when {
                    activation != null -> {
                        val item = checkNotNull(activation)
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text("کد خصوصی یک‌بارمصرف", style = ArianaTypography.CardTitle)
                            Text(
                                "این کد را فقط از راه خصوصیِ تأییدشده به همان مشتری برسانید. مشتری خودش رمز عبور را تعیین می‌کند. مهلت کد حداکثر ۱۵ دقیقه است.",
                                style = ArianaTypography.Secondary
                            )
                            // Non-selectable by design; no copy/share of the credential.
                            Text(item.code.chunked(16).joinToString("\n"), style = ArianaTypography.BodyMedium, modifier = Modifier.testTag("assistance_activation"))
                            TextButton(onClick = {
                                activation = null
                                managerIssuedCode = false
                                runAction("فهرست تازه نشد. دوباره تلاش کنید.") { refresh() }
                            }) { Text("کد را رساندم") }
                        }
                    }
                    mfa?.verified == true && unlockOnly -> {
                        Text("تأیید دومرحله‌ای انجام شد.", style = ArianaTypography.Secondary)
                    }
                    mfa?.verified == true && operator.prefersManagerInitiation &&
                        ((managerIssuance == ManagerIssuance.INVITATION && queue?.managerInvitationEnabled == true) ||
                            (managerIssuance == ManagerIssuance.RECOVERY &&
                                queue?.managerRecoveryEnabled == true && queue?.recoveryEnabled == true)) -> {
                        val mode = checkNotNull(managerIssuance)
                        VerifiedManagerIssuanceForm(
                            mode = mode,
                            busy = busy,
                            onCancel = { managerIssuance = null },
                            onIssue = { phone, name, currency ->
                                runAction("صدور کد تأیید نشد. اگر درخواست ثبت شده باشد، امکان صدور دوباره تا ۱۵ دقیقه وجود ندارد.") {
                                    try {
                                        val issued = if (mode == ManagerIssuance.INVITATION) {
                                            operator.inviteVerified(phone, checkNotNull(name), checkNotNull(currency), identityVerified = true)
                                        } else {
                                            operator.initiateVerifiedRecovery(phone, identityVerified = true)
                                        }
                                        managerIssuedCode = true
                                        activation = issued
                                    } finally {
                                        // Close the form after an uncertain result as well as a success.
                                        // No automatic retry or re-display of a possibly issued code.
                                        managerIssuance = null
                                    }
                                }
                            }
                        )
                    }
                    mfa?.verified == true && selected != null -> {
                        val request = checkNotNull(selected)
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(if (approval) "تأیید هویت مشتری" else "رد درخواست", style = ArianaTypography.CardTitle)
                            Text(request.phone, style = ArianaTypography.BodyMedium)
                            if (approval) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = identityChecked, onCheckedChange = { identityChecked = it }, enabled = !busy,
                                        modifier = Modifier.testTag("assistance_identity_check"))
                                    Text("هویت و مالکیت این شماره را مستقل از معلومات درخواست بررسی کردم.", style = ArianaTypography.Secondary)
                                }
                            } else {
                                Text("با رد این درخواست، هیچ کد یا دسترسی تازه صادر نمی‌شود.", style = ArianaTypography.Secondary)
                            }
                            Button(
                                onClick = {
                                    if (approval && !identityChecked) return@Button
                                    runAction("نتیجهٔ ثبت تأیید نشد. فهرست را تازه کنید؛ تأیید را بی‌بررسی تکرار نکنید.") {
                                        try {
                                            val confirmed = operator.review(request.id, approval, identityChecked)
                                            queue = queue?.let { before -> before.copy(requests = before.requests.filterNot { it.id == request.id }) }
                                            if (approval) {
                                                managerIssuedCode = false
                                                activation = checkNotNull(confirmed)
                                            } else {
                                                feedback = "درخواست رد شد."
                                            }
                                        } catch (e: Exception) {
                                            // A timeout may happen after a committed review; hide stale actions
                                            // until a fresh server response verifies what is still pending.
                                            queue = null
                                            throw e
                                        } finally {
                                            selected = null
                                            identityChecked = false
                                        }
                                    }
                                },
                                enabled = !busy && (!approval || identityChecked),
                                modifier = Modifier.testTag("assistance_confirm_review")
                            ) { Text(if (approval) "تأیید و صدور کد" else "رد درخواست") }
                            TextButton(onClick = { selected = null; identityChecked = false }, enabled = !busy) { Text("انصراف") }
                        }
                    }
                    mfa?.verified == true && queue != null -> {
                        val requests = checkNotNull(queue)
                        if (operator.prefersManagerInitiation && requests.managerInvitationEnabled) {
                            OutlinedButton(
                                onClick = { managerIssuance = ManagerIssuance.INVITATION; error = null; feedback = null },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().testTag("assistance_invite_open")
                            ) { Text("صدور کد فعال‌سازی برای مشتری") }
                        }
                        if (operator.prefersManagerInitiation && requests.managerRecoveryEnabled && requests.recoveryEnabled) {
                            OutlinedButton(
                                onClick = { managerIssuance = ManagerIssuance.RECOVERY; error = null; feedback = null },
                                enabled = !busy,
                                modifier = Modifier.fillMaxWidth().testTag("assistance_recovery_open")
                            ) { Text("صدور کد بازیابی برای مشتری") }
                        }
                        TextButton(onClick = {
                            runAction("فهرست تازه نشد. دوباره تلاش کنید.") { refresh() }
                        }, enabled = !busy) { Text("تازه‌سازی") }
                        if (requests.requests.isEmpty()) Text("درخواست باز ندارید.", style = ArianaTypography.Secondary)
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(requests.requests, key = { it.id }) { request ->
                                Card(colors = CardDefaults.cardColors(containerColor = ArianaColors.Background)) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                        Text(if (request.kind == AssistanceKind.PROVISIONING) "ایجاد حساب" else "بازیابی حساب", style = ArianaTypography.CardTitle)
                                        if (request.fullName.isNotBlank()) Text(request.fullName, style = ArianaTypography.BodyMedium)
                                        Text(request.phone, style = ArianaTypography.BodyMedium)
                                        if (request.kind == AssistanceKind.PROVISIONING) Text("واحد پول: " + request.currency, style = ArianaTypography.Secondary)
                                        val approvalAvailable = request.kind == AssistanceKind.PROVISIONING || requests.recoveryEnabled
                                        if (!approvalAvailable) Text("صدور کد بازیابی هنوز فعال نیست.", style = ArianaTypography.Secondary)
                                        Row {
                                            TextButton(
                                                onClick = { selected = request; approval = true; identityChecked = false; error = null },
                                                enabled = !busy && approvalAvailable,
                                                modifier = Modifier.testTag("assistance_approve_" + request.id)
                                            ) { Text("بررسی و تأیید") }
                                            TextButton(
                                                onClick = { selected = request; approval = false; identityChecked = false; error = null },
                                                enabled = !busy,
                                                modifier = Modifier.testTag("assistance_reject_" + request.id)
                                            ) { Text("رد") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    mfa?.verified == false -> {
                        val factors = checkNotNull(mfa).factors
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("برای مدیریت حساب‌ها، تأیید دومرحله‌ای با برنامهٔ رمزساز لازم است.", style = ArianaTypography.Secondary)
                            if (setup == null && factors.isEmpty()) {
                                Button(onClick = {
                                    runAction("راه‌اندازی رمزساز انجام نشد. دوباره تلاش کنید.") {
                                        val result = operator.enroll()
                                        setup = result
                                        selectedFactor = result.factor
                                        otp = ""
                                    }
                                }, enabled = !busy) { Text("راه‌اندازی برنامهٔ رمزساز") }
                            }
                            setup?.let { enrollment ->
                                Text("این کلید را در برنامهٔ رمزساز، در بخش ورود دستی کلید زمان‌دار وارد کنید. آن را با کسی شریک نسازید.", style = ArianaTypography.Secondary)
                                Text(enrollment.secret, style = ArianaTypography.BodyMedium)
                            }
                            if (factors.size > 1) factors.forEach { factor ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(
                                        selected = selectedFactor?.id == factor.id,
                                        onClick = { selectedFactor = factor; otp = "" },
                                        enabled = !busy
                                    )
                                    Text(factor.label, style = ArianaTypography.Secondary)
                                }
                            }
                            selectedFactor?.let { factor ->
                                OutlinedTextField(
                                    value = otp,
                                    onValueChange = { value -> otp = value.mapNotNull { it.digitToIntOrNull()?.digitToChar() }.take(6).joinToString("") },
                                    singleLine = true,
                                    enabled = !busy,
                                    shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label = { Text("کد شش‌رقمی رمزساز") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth().testTag("assistance_totp")
                                )
                                Button(
                                    onClick = {
                                        val input = otp
                                        otp = ""
                                        runAction("کد پذیرفته نشد یا اتصال قطع شد. کد تازهٔ رمزساز را بررسی کنید.") {
                                            operator.verify(factor.id, input)
                                            setup = null
                                            refresh()
                                        }
                                    },
                                    enabled = !busy && otp.length == 6
                                ) { Text("تأیید رمزساز") }
                            }
                        }
                    }
                    !busy -> TextButton(onClick = {
                        runAction("درخواست‌ها در دسترس نیستند. اتصال را بررسی کنید.") { refresh() }
                    }) { Text("تلاش دوباره") }
                }
            }
        }
    }
}

@Composable
private fun VerifiedManagerIssuanceForm(
    mode: ManagerIssuance,
    busy: Boolean,
    onCancel: () -> Unit,
    onIssue: (phone: String, name: String?, currency: Currency?) -> Unit,
) {
    val invitation = mode == ManagerIssuance.INVITATION
    // These are form values, not saved state, and leave memory with this form.
    var phone by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf<Currency?>(null) }
    var identityVerified by remember { mutableStateOf(false) }
    val e164 = com.example.domain.model.accountMobile(phone)
    val cleanName = name.trim().takeIf { value ->
        value.length in 2..100 && value.none { Character.isISOControl(it) }
    }
    val valid = e164 != null && (!invitation || (cleanName != null && currency != null))
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(if (invitation) "فعال‌سازی مشتریِ تأییدشده" else "بازیابی حساب مشتریِ تأییدشده", style = ArianaTypography.CardTitle)
        Text(
            if (invitation) {
                "برای مشتری حاضر یا تأییدشده کد صادر کنید. شماره، هویت و واحد پول را با مشتری بررسی کنید. رمز عبور را مدیر وارد نمی‌کند."
            } else {
                "پیش از صدور کد، هویت مشتری و مالکیت شمارهٔ ثبت‌شده را دوباره بررسی کنید. رمز جدید را فقط خود مشتری تعیین می‌کند."
            },
            style = ArianaTypography.Secondary
        )
        if (invitation) {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 100) { name = it; identityVerified = false } },
                enabled = !busy,
                singleLine = true,
                shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label = { Text("نام کامل مشتری") },
                modifier = Modifier.fillMaxWidth().testTag("assistance_invite_name")
            )
        }
        OutlinedTextField(
            value = phone,
            onValueChange = { if (it.length <= 32) { phone = it; identityVerified = false } },
            enabled = !busy,
            singleLine = true,
            shape = JahanStyle.ControlShape, colors = JahanStyle.fieldColors(), label = { Text("شماره موبایل مشتری") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth().testTag("assistance_invite_phone")
        )
        if (invitation) {
            Text("واحد پول حساب", style = ArianaTypography.BodyMedium)
            Currency.entries.forEach { option ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = currency == option,
                        onClick = { currency = option; identityVerified = false },
                        enabled = !busy,
                        modifier = Modifier.testTag("assistance_invite_currency_" + option.code)
                    )
                    Text(option.persianName, style = ArianaTypography.Secondary)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = identityVerified,
                onCheckedChange = { identityVerified = it },
                enabled = !busy && valid,
                modifier = Modifier.testTag("assistance_invite_identity")
            )
            Text(
                if (invitation) "هویت مشتری، مالکیت شماره و واحد پول انتخاب‌شده را تأیید کردم."
                else "هویت مشتری و مالکیت شمارهٔ ثبت‌شده را تأیید کردم.",
                style = ArianaTypography.Secondary
            )
        }
        Button(
            onClick = {
                if (identityVerified && valid && e164 != null) onIssue(e164, cleanName, currency)
            },
            enabled = !busy && identityVerified && valid,
            modifier = Modifier.testTag("assistance_invite_confirm")
        ) { Text("صدور کد خصوصی") }
        TextButton(onClick = onCancel, enabled = !busy) { Text("انصراف") }
    }
}
