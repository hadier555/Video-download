package com.example.safelock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.safelock.security.AutoLockTimeout
import com.example.safelock.security.LockCredentialType
import com.example.safelock.security.SafeLockSettings

@Composable
fun SafeLockSettingsScreen(
    settings: SafeLockSettings,
    darkMode: Boolean,
    biometricAvailable: Boolean,
    usedBytes: Long,
    availableBytes: Long,
    onDarkModeChange: (Boolean) -> Unit,
    onBiometricChange: (Boolean) -> Unit,
    onAutoLockChange: (AutoLockTimeout) -> Unit,
    onLockAppLaunchChange: (Boolean) -> Unit,
    onSecureDeleteChange: (Boolean) -> Unit,
    onBlockScreenshotsChange: (Boolean) -> Unit,
    onChangeCredential: (String, LockCredentialType, String, (Boolean, String) -> Unit) -> Unit,
    onRotateRecoveryKey: (String, (String?, String) -> Unit) -> Unit,
    onResetVault: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var showChangeCredDialog by remember { mutableStateOf(false) }
    var showTimeoutDialog by remember { mutableStateOf(false) }
    var showRecoveryRotateDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("safelock_settings_back")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text("Safe Lock Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Security, encryption & auto-lock controls", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Security & Lock Controls
        item {
            SettingsCard {
                SettingsRow(
                    icon = Icons.Rounded.Lock,
                    title = "Change PIN / Password",
                    subtitle = "Current: ${settings.credentialType.label}",
                    onClick = { showChangeCredDialog = true }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    icon = Icons.Rounded.Key,
                    title = "Generate New Recovery Key",
                    subtitle = "Rotate backup key while keeping all files encrypted",
                    onClick = { showRecoveryRotateDialog = true }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    icon = Icons.Rounded.Timer,
                    title = "Auto-Lock Timeout",
                    subtitle = settings.autoLockTimeout.label,
                    onClick = { showTimeoutDialog = true }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    icon = Icons.Rounded.Fingerprint,
                    title = "Biometric Unlock",
                    subtitle = if (biometricAvailable) "Use fingerprint or face unlock" else "No biometric enrolled on this device",
                    checked = settings.biometricEnabled && biometricAvailable,
                    enabled = biometricAvailable,
                    onCheckedChange = onBiometricChange
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    icon = Icons.Rounded.Shield,
                    title = "Lock Entire App on Launch",
                    subtitle = "Require Safe Lock authentication whenever the app starts",
                    checked = settings.lockEntireAppOnLaunch,
                    enabled = true,
                    onCheckedChange = onLockAppLaunchChange
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    icon = Icons.Rounded.DeleteForever,
                    title = "Secure Delete Overwrite",
                    subtitle = "Overwrite deleted vault & temp files with zeros before removing",
                    checked = settings.secureDeleteOverwrite,
                    enabled = true,
                    onCheckedChange = onSecureDeleteChange
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsToggleRow(
                    icon = Icons.Rounded.Shield,
                    title = "Block Screenshots & Screen Share",
                    subtitle = "Enables FLAG_SECURE (note: hides Safe Lock in streaming previews)",
                    checked = settings.blockScreenshots,
                    enabled = true,
                    onCheckedChange = onBlockScreenshotsChange
                )
            }
        }

        // Theme & Storage Info
        item {
            SettingsCard {
                SettingsToggleRow(
                    icon = Icons.Rounded.DarkMode,
                    title = "Dark Theme",
                    subtitle = "Switch between Light and Dark appearance",
                    checked = darkMode,
                    enabled = true,
                    onCheckedChange = onDarkModeChange
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    icon = Icons.Rounded.Shield,
                    title = "Vault Storage Usage",
                    subtitle = "Used: ${formatBytes(usedBytes)} • Free: ${formatBytes(availableBytes)}",
                    onClick = {}
                )
            }
        }

        // Privacy, About & Reset
        item {
            SettingsCard {
                SettingsRow(
                    icon = Icons.Rounded.Policy,
                    title = "Privacy Policy",
                    subtitle = "On-device encryption & zero cloud vault backups",
                    onClick = { showPrivacyDialog = true }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    icon = Icons.Rounded.Info,
                    title = "About Safe Lock",
                    subtitle = "Your Privacy, Your Control.",
                    onClick = { showAboutDialog = true }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsRow(
                    icon = Icons.Rounded.DeleteForever,
                    title = "Reset & Erase Safe Lock",
                    subtitle = "Permanently wipe all encrypted files and credentials",
                    onClick = { showResetConfirm = true }
                )
            }
        }
    }

    if (showTimeoutDialog) {
        AlertDialog(
            onDismissRequest = { showTimeoutDialog = false },
            title = { Text("Auto-Lock Timeout") },
            text = {
                Column {
                    AutoLockTimeout.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAutoLockChange(option)
                                    showTimeoutDialog = false
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            RadioButton(
                                selected = settings.autoLockTimeout == option,
                                onClick = {
                                    onAutoLockChange(option)
                                    showTimeoutDialog = false
                                }
                            )
                            Text(option.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTimeoutDialog = false }) { Text("Close") } }
        )
    }

    if (showChangeCredDialog) {
        ChangeCredentialDialog(
            onDismiss = { showChangeCredDialog = false },
            onSubmit = onChangeCredential
        )
    }

    if (showRecoveryRotateDialog) {
        RotateRecoveryDialog(
            onDismiss = { showRecoveryRotateDialog = false },
            onRotate = onRotateRecoveryKey
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("Safe Lock Privacy Policy") },
            text = {
                Text(
                    "• All private files are encrypted locally using AES-256-GCM with unique random 12-byte IVs per chunk.\n" +
                        "• Encryption keys are protected by Android Keystore and an optional user-saved Recovery Key.\n" +
                        "• PINs and passwords are never stored in plain text (PBKDF2WithHmacSHA256, 40,000 iterations).\n" +
                        "• Vault files and metadata are excluded from Android cloud backups and device transfers.\n" +
                        "• Optional Block Screenshots toggle enables FLAG_SECURE on sensitive vault screens.\n" +
                        "• Temporary decrypted files are wiped when previews close, when Safe Lock locks, and on startup."
                )
            },
            confirmButton = { TextButton(onClick = { showPrivacyDialog = false }) { Text("OK") } }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("About Safe Lock") },
            text = {
                Text(
                    "Safe Lock — \"Your Privacy, Your Control.\"\n\n" +
                        "Private encrypted vault integrated with ClipFetch browser & media tools.\n" +
                        "Built with chunked AES-256-GCM streaming encryption, Android Keystore key wrapping, " +
                        "PBKDF2 credential hashing, and native Android BiometricPrompt."
                )
            },
            confirmButton = { TextButton(onClick = { showAboutDialog = false }) { Text("OK") } }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Erase All Private Files?") },
            text = { Text("This permanently deletes every encrypted file, thumbnail, and credential inside Safe Lock. This cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onResetVault()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SafeLockTokens.RoseAlert)
                ) { Text("Erase Everything") }
            },
            dismissButton = { TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            content()
        }
    }
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ChangeCredentialDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, LockCredentialType, String, (Boolean, String) -> Unit) -> Unit
) {
    var current by remember { mutableStateOf("") }
    var newType by remember { mutableStateOf(LockCredentialType.PIN_4) }
    var newSecret by remember { mutableStateOf("") }
    var confirmSecret by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change PIN / Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it },
                    label = { Text("Current PIN / Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LockCredentialType.entries.forEach { t ->
                        FilterChip(
                            selected = newType == t,
                            onClick = { newType = t; newSecret = ""; confirmSecret = "" },
                            label = {
                                Text(
                                    when (t) {
                                        LockCredentialType.PIN_4 -> "4-PIN"
                                        LockCredentialType.PIN_6 -> "6-PIN"
                                        LockCredentialType.PASSWORD -> "Pass"
                                    }
                                )
                            }
                        )
                    }
                }
                val isPin = newType != LockCredentialType.PASSWORD
                val minLen = if (newType == LockCredentialType.PIN_4) 4 else 6
                OutlinedTextField(
                    value = newSecret,
                    onValueChange = { newSecret = if (isPin) it.filter(Char::isDigit).take(minLen) else it },
                    label = { Text("New ${newType.label}") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password),
                    singleLine = true
                )
                OutlinedTextField(
                    value = confirmSecret,
                    onValueChange = { confirmSecret = if (isPin) it.filter(Char::isDigit).take(minLen) else it },
                    label = { Text("Confirm new ${newType.label}") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = if (isPin) KeyboardType.NumberPassword else KeyboardType.Password),
                    singleLine = true
                )
                status?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val minLen = if (newType == LockCredentialType.PIN_4) 4 else 6
                when {
                    newSecret.length < minLen -> status = "Enter at least $minLen characters."
                    newSecret != confirmSecret -> status = "New entries do not match."
                    else -> onSubmit(current, newType, newSecret) { ok, msg ->
                        if (ok) onDismiss() else status = msg
                    }
                }
            }) { Text("Update") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun RotateRecoveryDialog(
    onDismiss: () -> Unit,
    onRotate: (String, (String?, String) -> Unit) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var current by remember { mutableStateOf("") }
    var generatedKey by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rotate Recovery Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (generatedKey == null) {
                    Text(
                        "Enter your current PIN/password to generate a new Recovery Key. Any previous Recovery Key will stop working.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = current,
                        onValueChange = { current = it },
                        label = { Text("Current PIN / Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                } else {
                    Text("Save this new Recovery Key securely:", style = MaterialTheme.typography.bodySmall)
                    Text(
                        generatedKey!!,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = { clipboard.setText(AnnotatedString(generatedKey!!)) }) {
                        Text("Copy Key")
                    }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            if (generatedKey == null) {
                Button(onClick = {
                    onRotate(current) { key, msg ->
                        generatedKey = key
                        message = msg
                    }
                }) { Text("Generate") }
            } else {
                Button(onClick = onDismiss) { Text("Done") }
            }
        },
        dismissButton = {
            if (generatedKey == null) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
