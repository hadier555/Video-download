package com.example.safelock.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.safelock.security.LockCredentialType
import com.example.safelock.security.SafeLockSettings

@Composable
fun SafeLockAuthScreen(
    settings: SafeLockSettings,
    authError: String?,
    lockoutSeconds: Int,
    pendingRecoveryKey: String?,
    biometricAvailable: Boolean,
    isBusy: Boolean = false,
    onSetupSubmit: (LockCredentialType, String, Boolean) -> Unit,
    onRecoveryKeyConfirmed: () -> Unit,
    onUnlockSubmit: (String) -> Unit,
    onBiometricClick: () -> Unit,
    onRecoverWithKey: (String, LockCredentialType, String, (Boolean, String) -> Unit) -> Unit,
    onResetVault: () -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SafeLockTokens.heroGradient()),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 460.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when {
                pendingRecoveryKey != null -> RecoveryKeyBackupView(
                    recoveryKey = pendingRecoveryKey,
                    onConfirmSaved = onRecoveryKeyConfirmed
                )
                !settings.isSetupComplete -> SetupVaultView(
                    authError = authError,
                    isBusy = isBusy,
                    onSetupSubmit = onSetupSubmit,
                    onClearError = onClearError
                )
                else -> UnlockVaultView(
                    settings = settings,
                    authError = authError,
                    lockoutSeconds = lockoutSeconds,
                    biometricAvailable = biometricAvailable,
                    isBusy = isBusy,
                    onUnlockSubmit = onUnlockSubmit,
                    onBiometricClick = onBiometricClick,
                    onRecoverWithKey = onRecoverWithKey,
                    onResetVault = onResetVault,
                    onClearError = onClearError
                )
            }
        }
    }
}

@Composable
private fun SafeLockBrandHeader(title: String = "Safe Lock", subtitle: String) {
    Image(
        painter = painterResource(id = R.drawable.safe_lock_shield_1798772180207),
        contentDescription = "Safe Lock security shield",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(80.dp)
            .clip(RoundedCornerShape(22.dp))
            .border(1.5.dp, SafeLockTokens.CyanGlow.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
    )
    Spacer(modifier = Modifier.height(10.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.ExtraBold,
        color = Color.White,
        textAlign = TextAlign.Center
    )
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = SafeLockTokens.CyanGlow,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun SetupVaultView(
    authError: String?,
    isBusy: Boolean,
    onSetupSubmit: (LockCredentialType, String, Boolean) -> Unit,
    onClearError: () -> Unit
) {
    // Default strictly to custom 4-digit PIN inside Safe Lock (separate from phone lock!)
    var selectedType by remember { mutableStateOf(LockCredentialType.PIN_4) }
    var useAdvancedOptions by remember { mutableStateOf(false) }

    // 2-step PIN keypad flow: Step 1 = enter new code, Step 2 = confirm new code
    var firstPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var isConfirmStep by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var passwordConfirm by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val isPinMode = selectedType != LockCredentialType.PASSWORD
    val pinLength = if (selectedType == LockCredentialType.PIN_6) 6 else 4

    val headline = when {
        !isPinMode -> "Create Vault Password"
        isConfirmStep -> "Confirm Your $pinLength-Digit Code"
        else -> "Set Your Own $pinLength-Digit Code"
    }
    val subtitle = when {
        !isPinMode -> "Separate password just for Safe Lock (not your phone lock)"
        isConfirmStep -> "Re-enter the same $pinLength digits to confirm"
        else -> "Apna alag $pinLength-digit code banayein (phone password nahi)"
    }

    SafeLockBrandHeader(title = headline, subtitle = subtitle)
    Spacer(modifier = Modifier.height(14.dp))

    if (useAdvancedOptions) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LockCredentialType.entries.forEach { type ->
                FilterChip(
                    selected = selectedType == type,
                    onClick = {
                        selectedType = type
                        firstPin = ""
                        confirmPin = ""
                        isConfirmStep = false
                        passwordInput = ""
                        passwordConfirm = ""
                        localError = null
                        onClearError()
                    },
                    label = {
                        Text(
                            when (type) {
                                LockCredentialType.PIN_4 -> "4-Digit"
                                LockCredentialType.PIN_6 -> "6-Digit"
                                LockCredentialType.PASSWORD -> "Password"
                            },
                            maxLines = 1
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SafeLockTokens.ElectricBlue,
                        selectedLabelColor = Color.White,
                        labelColor = Color.White.copy(alpha = 0.85f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("safelock_type_${type.name.lowercase()}")
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    if (isPinMode) {
        val currentDigits = if (isConfirmStep) confirmPin else firstPin

        // Step indicator dots
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(pinLength) { idx ->
                val filled = idx < currentDigits.length
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (filled) SafeLockTokens.CyanGlow else Color.White.copy(alpha = 0.22f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (isBusy) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                CircularProgressIndicator(
                    color = SafeLockTokens.CyanGlow,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
                Text("Creating your encrypted Safe Lock...", color = Color.White, style = MaterialTheme.typography.bodySmall)
            }
        } else {
            val errorMsg = localError ?: authError
            AnimatedVisibility(visible = !errorMsg.isNullOrBlank()) {
                Text(
                    text = errorMsg.orEmpty(),
                    color = SafeLockTokens.RoseAlert,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        PinPad(
            enabled = !isBusy,
            showBiometric = false, // Always custom code during setup (never phone lock)
            onDigit = { digit ->
                localError = null
                onClearError()
                if (!isConfirmStep) {
                    if (firstPin.length < pinLength) {
                        val next = firstPin + digit
                        firstPin = next
                        if (next.length == pinLength) {
                            isConfirmStep = true
                        }
                    }
                } else {
                    if (confirmPin.length < pinLength) {
                        val next = confirmPin + digit
                        confirmPin = next
                        if (next.length == pinLength) {
                            if (next == firstPin) {
                                // Strictly false for biometric by default so Safe Lock stays separate from phone lock
                                onSetupSubmit(selectedType, next, false)
                            } else {
                                localError = "Code match nahi hua. Dobara enter karein."
                                confirmPin = ""
                            }
                        }
                    }
                }
            },
            onBackspace = {
                localError = null
                if (isConfirmStep) {
                    if (confirmPin.isNotEmpty()) {
                        confirmPin = confirmPin.dropLast(1)
                    } else {
                        isConfirmStep = false
                    }
                } else if (firstPin.isNotEmpty()) {
                    firstPin = firstPin.dropLast(1)
                }
            },
            onBiometric = {}
        )

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isConfirmStep) {
                TextButton(onClick = {
                    isConfirmStep = false
                    firstPin = ""
                    confirmPin = ""
                    localError = null
                }) {
                    Text("Change Code", color = Color.White.copy(alpha = 0.85f))
                }
            }
            TextButton(onClick = { useAdvancedOptions = !useAdvancedOptions }) {
                Text(
                    if (useAdvancedOptions) "Hide Options" else "Use 6-Digit or Password",
                    color = SafeLockTokens.CyanGlow
                )
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SafeLockTokens.GlassDarkSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SafeLockTokens.GlassDarkBorder, RoundedCornerShape(22.dp))
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = { passwordInput = it.take(64); localError = null; onClearError() },
                    label = { Text("Custom Safe Lock Password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "Toggle visibility",
                                tint = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    },
                    colors = glassTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("safelock_setup_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = passwordConfirm,
                    onValueChange = { passwordConfirm = it.take(64); localError = null; onClearError() },
                    label = { Text("Confirm Password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    colors = glassTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("safelock_setup_confirm")
                )
                val err = localError ?: authError
                if (!err.isNullOrBlank()) {
                    Text(
                        text = err,
                        color = SafeLockTokens.RoseAlert,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        when {
                            passwordInput.length < 6 -> localError = "Enter at least 6 characters."
                            passwordInput != passwordConfirm -> localError = "Passwords do not match."
                            else -> onSetupSubmit(LockCredentialType.PASSWORD, passwordInput, false)
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = SafeLockTokens.ElectricBlue),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("safelock_create_btn")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        Text("Create Safe Lock", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecoveryKeyBackupView(
    recoveryKey: String,
    onConfirmSaved: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    var acknowledged by remember { mutableStateOf(false) }

    SafeLockBrandHeader(
        title = "Your Code Is Ready!",
        subtitle = "Save this Recovery Key in case you forget your 4-digit code."
    )
    Spacer(modifier = Modifier.height(16.dp))

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = SafeLockTokens.GlassDarkSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SafeLockTokens.AmberWarn.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Rounded.Key,
                contentDescription = null,
                tint = SafeLockTokens.AmberWarn,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "One-Time Recovery Key",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SafeLockTokens.DeepNavy,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, SafeLockTokens.CyanGlow.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            ) {
                Text(
                    text = recoveryKey,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = SafeLockTokens.CyanGlow,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(recoveryKey))
                    copied = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    if (copied) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = if (copied) SafeLockTokens.EmeraldShield else Color.White
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (copied) "Copied to Clipboard" else "Copy Recovery Key",
                    color = Color.White
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "Safe Lock never stores your 4-digit code or Recovery Key in plain text. If you lose both, encrypted files cannot be recovered.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { acknowledged = !acknowledged }
            ) {
                Checkbox(
                    checked = acknowledged,
                    onCheckedChange = { acknowledged = it },
                    colors = CheckboxDefaults.colors(
                        checkedColor = SafeLockTokens.EmeraldShield,
                        uncheckedColor = Color.White.copy(alpha = 0.7f)
                    )
                )
                Text(
                    "I saved my Recovery Key somewhere safe",
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onConfirmSaved,
                enabled = acknowledged,
                colors = ButtonDefaults.buttonColors(containerColor = SafeLockTokens.ElectricBlue),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("safelock_recovery_saved_btn")
            ) {
                Text("Enter Safe Lock", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun UnlockVaultView(
    settings: SafeLockSettings,
    authError: String?,
    lockoutSeconds: Int,
    biometricAvailable: Boolean,
    isBusy: Boolean,
    onUnlockSubmit: (String) -> Unit,
    onBiometricClick: () -> Unit,
    onRecoverWithKey: (String, LockCredentialType, String, (Boolean, String) -> Unit) -> Unit,
    onResetVault: () -> Unit,
    onClearError: () -> Unit
) {
    val isPin = settings.credentialType != LockCredentialType.PASSWORD
    val pinLength = if (settings.credentialType == LockCredentialType.PIN_4) 4 else 6
    var entered by remember { mutableStateOf("") }
    var showRecoveryDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    SafeLockBrandHeader(
        title = "Unlock Safe Lock",
        subtitle = "Enter your ${settings.credentialType.label}"
    )
    Spacer(modifier = Modifier.height(18.dp))

    if (isPin) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(pinLength) { idx ->
                val filled = idx < entered.length
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (filled) SafeLockTokens.CyanGlow else Color.White.copy(alpha = 0.22f))
                        .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    } else {
        OutlinedTextField(
            value = entered,
            onValueChange = { entered = it; onClearError() },
            label = { Text("Enter Safe Lock Password") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            colors = glassTextFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("safelock_password_input")
        )
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = { onUnlockSubmit(entered) },
            enabled = !isBusy && lockoutSeconds <= 0 && entered.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = SafeLockTokens.ElectricBlue),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("safelock_unlock_btn")
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Unlock Safe Lock", fontWeight = FontWeight.Bold)
        }
    }

    if (isBusy) {
        CircularProgressIndicator(color = SafeLockTokens.CyanGlow, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
    } else if (authError != null || lockoutSeconds > 0) {
        Text(
            text = if (lockoutSeconds > 0) "Too many attempts. Wait ${lockoutSeconds}s." else authError.orEmpty(),
            color = SafeLockTokens.RoseAlert,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp).testTag("safelock_auth_error")
        )
    }

    if (isPin) {
        Spacer(modifier = Modifier.height(16.dp))
        PinPad(
            enabled = !isBusy && lockoutSeconds <= 0,
            showBiometric = settings.biometricEnabled && biometricAvailable,
            onDigit = { d ->
                if (entered.length < pinLength) {
                    onClearError()
                    val next = entered + d
                    entered = next
                    if (next.length == pinLength) {
                        onUnlockSubmit(next)
                        entered = ""
                    }
                }
            },
            onBackspace = { if (entered.isNotEmpty()) entered = entered.dropLast(1) },
            onBiometric = onBiometricClick
        )
    } else if (settings.biometricEnabled && biometricAvailable) {
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onBiometricClick,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.height(48.dp)
        ) {
            Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = SafeLockTokens.CyanGlow)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Unlock with Fingerprint", color = Color.White)
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    TextButton(
        onClick = { showRecoveryDialog = true },
        modifier = Modifier.testTag("safelock_forgot_btn")
    ) {
        Text("Forgot Code / Password?", color = SafeLockTokens.CyanGlow)
    }

    if (showRecoveryDialog) {
        RecoveryDialog(
            onDismiss = { showRecoveryDialog = false },
            onRecover = onRecoverWithKey,
            onOpenWipeConfirm = {
                showRecoveryDialog = false
                showResetConfirm = true
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = SafeLockTokens.RoseAlert) },
            title = { Text("Reset & Erase Safe Lock?") },
            text = {
                Text("Without your 4-digit code or Recovery Key, AES-256-GCM encrypted files cannot be decrypted. Resetting permanently removes stored vault files so you can set a new code.")
            },
            confirmButton = {
                Button(
                    onClick = { showResetConfirm = false; onResetVault() },
                    colors = ButtonDefaults.buttonColors(containerColor = SafeLockTokens.RoseAlert)
                ) { Text("Erase & Reset") }
            },
            dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PinPad(
    enabled: Boolean,
    showBiometric: Boolean,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onBiometric: () -> Unit
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9")
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { digit ->
                    PinKeyButton(
                        label = digit,
                        enabled = enabled,
                        onClick = { onDigit(digit) },
                        modifier = Modifier.testTag("safelock_pin_$digit")
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(CircleShape)
                    .clickable(enabled = showBiometric) { onBiometric() },
                contentAlignment = Alignment.Center
            ) {
                if (showBiometric) {
                    Icon(
                        Icons.Rounded.Fingerprint,
                        contentDescription = "Unlock with fingerprint",
                        tint = SafeLockTokens.CyanGlow,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            PinKeyButton(
                label = "0",
                enabled = enabled,
                onClick = { onDigit("0") },
                modifier = Modifier.testTag("safelock_pin_0")
            )
            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(CircleShape)
                    .clickable(enabled = enabled, onClick = onBackspace)
                    .testTag("safelock_pin_back"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Backspace,
                    contentDescription = "Delete digit",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
private fun PinKeyButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.14f),
        modifier = modifier
            .size(70.dp)
            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
            )
        }
    }
}

@Composable
private fun RecoveryDialog(
    onDismiss: () -> Unit,
    onRecover: (String, LockCredentialType, String, (Boolean, String) -> Unit) -> Unit,
    onOpenWipeConfirm: () -> Unit
) {
    var recoveryInput by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Recover Safe Lock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Enter your saved Recovery Key to restore access and set a new 4-digit code.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = recoveryInput,
                    onValueChange = { recoveryInput = it },
                    label = { Text("SLK-XXXX-XXXX-XXXX-XXXX-XXXX") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { newPin = it.filter(Char::isDigit).take(4) },
                    label = { Text("New 4-digit code") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                statusText?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = onOpenWipeConfirm) {
                    Text("Lost Recovery Key? Reset & Erase Vault", color = SafeLockTokens.RoseAlert)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (newPin.length != 4) {
                        statusText = "Enter a 4-digit new code."
                    } else {
                        onRecover(recoveryInput, LockCredentialType.PIN_4, newPin) { ok, msg ->
                            if (ok) onDismiss() else statusText = msg
                        }
                    }
                }
            ) { Text("Restore Access") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun glassTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedBorderColor = SafeLockTokens.CyanGlow,
    unfocusedBorderColor = Color.White.copy(alpha = 0.35f),
    focusedLabelColor = SafeLockTokens.CyanGlow,
    unfocusedLabelColor = Color.White.copy(alpha = 0.7f),
    cursorColor = SafeLockTokens.CyanGlow
)
