package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.firebase.PortalConnectionStatus
import com.example.data.firebase.PortalDatabaseUiState
import com.example.security.SecuritySettings
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BdsExcelGreen
import com.example.ui.theme.BdsNavy
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralErrorBg
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun SecuritySettingsDialog(
    username: String,
    hasLocalAccount: Boolean,
    isFirebaseSignedIn: Boolean,
    firebaseEmail: String,
    registrationStatusLabel: String,
    isRestrictedMode: Boolean,
    portalDb: PortalDatabaseUiState,
    settings: SecuritySettings,
    isBiometricAvailable: Boolean,
    onUpdateSettings: (SecuritySettings) -> Unit,
    onChangePassword: (current: String, next: String, confirm: String) -> Result<Unit>,
    onOpenRegistration: () -> Unit,
    onReconnectPortal: () -> Unit,
    onLockApp: () -> Unit,
    onDismiss: () -> Unit
) {
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var passwordSuccess by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("security_settings_dialog"),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 650.dp)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Zabezpečení a účet",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Vlastník zařízení: $username",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BdsIceBluePanel {
                        Text(
                            text = "Registrace Firebase: $registrationStatusLabel",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when {
                                isFirebaseSignedIn && !isRestrictedMode ->
                                    "Účet připojen (${firebaseEmail.ifBlank { "Google" }}). Funkce jsou aktivní dle oprávnění."
                                isFirebaseSignedIn ->
                                    "Účet připojen (${firebaseEmail.ifBlank { "Google" }}). Stav a služby spravujete v registračním menu."
                                isRestrictedMode ->
                                    "Bez schválené registrace je část funkcí omezena. Můžete aplikaci prohlížet a registrovat se."
                                else ->
                                    "Všechny funkce jsou aktuálně povoleny."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                onDismiss()
                                onOpenRegistration()
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isFirebaseSignedIn) "Registrační menu a služby" else "Otevřít registraci")
                        }
                    }

                    // Live Cloud Firestore connection card
                    val connColor = when {
                        portalDb.isOfflineMode -> AmberWarning
                        portalDb.hasPendingWrites -> BdsNavy
                        portalDb.connectionStatus == PortalConnectionStatus.CONNECTED -> BdsExcelGreen
                        portalDb.connectionStatus == PortalConnectionStatus.CONNECTING ||
                            portalDb.connectionStatus == PortalConnectionStatus.AUTH_REQUIRED ->
                            MaterialTheme.colorScheme.tertiary
                        else -> CoralError
                    }
                    val connLabel = when {
                        portalDb.isOfflineMode && portalDb.hasPendingWrites ->
                            "Offline • čeká na odeslání"
                        portalDb.isOfflineMode ->
                            "Offline režim (mezipaměť)"
                        portalDb.hasPendingWrites ->
                            "Čeká na odeslání do cloudu"
                        else -> portalDb.connectionStatus.labelCs
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Cloud Firestore (${portalDb.projectId})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = BdsNavy
                                )
                                Text(
                                    text = connLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = connColor
                                )
                            }
                            Text(
                                text = "Databáze: ${portalDb.databaseName} • cipy: ${portalDb.cipy.size} • obyvatele: ${portalDb.obyvatele.size}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!portalDb.errorMessage.isNullOrBlank()) {
                                Text(
                                    text = portalDb.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CoralError
                                )
                            }
                            OutlinedButton(
                                onClick = onReconnectPortal,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Znovu připojit k databázi")
                            }
                        }
                    }
                    // Rotation lock toggle
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ScreenLockPortrait,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "Zámek otáčení obrazovky",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Drží aplikaci pevně na výšku",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = settings.rotationLocked,
                                    onCheckedChange = { locked ->
                                        onUpdateSettings(settings.copy(rotationLocked = locked))
                                    },
                                    modifier = Modifier.testTag("rotation_lock_switch")
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Zůstat trvale přihlášen",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Nevyžadovat jméno a heslo při každém spuštění aplikace",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.stayLoggedIn,
                                    onCheckedChange = { stayLoggedIn ->
                                        onUpdateSettings(
                                            settings.copy(
                                                stayLoggedIn = stayLoggedIn,
                                                autoLockOnBackground = if (stayLoggedIn) false else settings.autoLockOnBackground
                                            )
                                        )
                                    },
                                    modifier = Modifier.testTag("stay_logged_in_switch")
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Automaticky zamknout na pozadí",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Vyžádá heslo nebo biometrii po opuštění aplikace",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.autoLockOnBackground,
                                    onCheckedChange = { autoLock ->
                                        onUpdateSettings(
                                            settings.copy(
                                                autoLockOnBackground = autoLock,
                                                stayLoggedIn = if (autoLock) false else settings.stayLoggedIn
                                            )
                                        )
                                    },
                                    modifier = Modifier.testTag("auto_lock_switch")
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Fingerprint,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "Přihlášení otiskem / obličejem",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = if (isBiometricAvailable) {
                                                "Rychlé odemčení po prvním přihlášení"
                                            } else {
                                                "Biometrie není v zařízení nastavena"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = settings.biometricEnabled && isBiometricAvailable,
                                    enabled = isBiometricAvailable,
                                    onCheckedChange = { enabled ->
                                        onUpdateSettings(settings.copy(biometricEnabled = enabled))
                                    },
                                    modifier = Modifier.testTag("biometric_lock_switch")
                                )
                            }
                        }
                    }

                    if (hasLocalAccount) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Změna hesla",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = {
                            currentPassword = it
                            passwordError = null
                            passwordSuccess = false
                        },
                        label = { Text("Současné heslo") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = newPassword,
                        onValueChange = {
                            newPassword = it
                            passwordError = null
                            passwordSuccess = false
                        },
                        label = { Text("Nové heslo (min. 4 znaky)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = {
                            confirmPassword = it
                            passwordError = null
                            passwordSuccess = false
                        },
                        label = { Text("Potvrzení nového hesla") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!passwordError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = CoralErrorBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = passwordError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (passwordSuccess) {
                        BdsIceBluePanel {
                            Text(
                                text = "Heslo bylo úspěšně změněno.",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Button(
                        onClick = {
                            val res = onChangePassword(currentPassword, newPassword, confirmPassword)
                            res.onSuccess {
                                currentPassword = ""
                                newPassword = ""
                                confirmPassword = ""
                                passwordError = null
                                passwordSuccess = true
                            }.onFailure { err ->
                                passwordError = err.message ?: "Změna hesla se nezdařila."
                                passwordSuccess = false
                            }
                        },
                            shape = RoundedCornerShape(10.dp),
                            enabled = currentPassword.isNotEmpty() && newPassword.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Uložit nové heslo")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (hasLocalAccount) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onLockApp()
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dialog_lock_app_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text("Zamknout")
                        }
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Zavřít")
                    }
                }
            }
        }
    }
}
