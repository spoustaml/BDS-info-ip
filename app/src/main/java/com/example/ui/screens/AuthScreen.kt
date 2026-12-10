package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Bolt
import com.example.BuildConfig
import com.example.R
import com.example.security.AuthManager
import com.example.ui.components.BdsCard
import com.example.ui.components.BdsGreenButton
import com.example.ui.components.BdsIceBluePanel
import com.example.ui.components.BdsPrimaryButton
import com.example.ui.theme.BdsNavy
import com.example.ui.theme.CoralErrorBg

@Composable
fun AuthScreen(
    isSetupMode: Boolean,
    initialUsername: String,
    rememberUsername: Boolean,
    stayLoggedIn: Boolean = true,
    canUseBiometrics: Boolean,
    errorMessage: String?,
    lockoutSecondsRemaining: Int,
    onRememberUsernameChange: (Boolean) -> Unit,
    onStayLoggedInChange: (Boolean) -> Unit = {},
    onSubmitSetup: (username: String, password: String, confirmPassword: String) -> Unit,
    onSubmitLogin: (username: String, password: String) -> Unit,
    onTriggerBiometric: () -> Unit,
    onQuickDevLogin: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var username by remember(isSetupMode, initialUsername, rememberUsername) {
        mutableStateOf(
            when {
                !isSetupMode && rememberUsername && initialUsername.isNotBlank() -> initialUsername
                BuildConfig.DEBUG -> initialUsername.ifBlank { AuthManager.DEV_DEFAULT_USERNAME }
                else -> ""
            }
        )
    }
    var password by remember(isSetupMode) {
        mutableStateOf(if (BuildConfig.DEBUG) AuthManager.DEV_DEFAULT_PASSWORD else "")
    }
    var confirmPassword by remember(isSetupMode) {
        mutableStateOf(if (BuildConfig.DEBUG) AuthManager.DEV_DEFAULT_PASSWORD else "")
    }
    var passwordVisible by remember { mutableStateOf(false) }
    var hasAutoTriggeredBiometric by remember(isSetupMode) { mutableStateOf(false) }

    LaunchedEffect(isSetupMode, canUseBiometrics, lockoutSecondsRemaining) {
        if (!isSetupMode &&
            canUseBiometrics &&
            lockoutSecondsRemaining <= 0 &&
            !hasAutoTriggeredBiometric
        ) {
            hasAutoTriggeredBiometric = true
            onTriggerBiometric()
        }
    }

    val submitAction = {
        if (isSetupMode) {
            onSubmitSetup(username, password, confirmPassword)
        } else {
            onSubmitLogin(username, password)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // BDS Portál Brand Header with uploaded icon
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_bds_brand_logo),
                    contentDescription = "Ikona BDS - Info čip",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "BDS - Info čip",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Zabezpečený přístup k databázi čipů",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            BdsCard {
                Text(
                    text = if (isSetupMode) "Nastavení přihlášení" else "Přihlášení do aplikace",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isSetupMode) {
                        "Vytvořte si lokální jméno a heslo vlastníka telefonu. Heslo se ukládá šifrovaně přímo v zařízení."
                    } else {
                        "Zadejte přihlašovací údaje pro odemčení čtečky a databáze."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (BuildConfig.DEBUG) {
                    Spacer(modifier = Modifier.height(12.dp))
                    BdsGreenButton(
                        text = "Rychlé přihlášení (Vývojový režim – bez hesla)",
                        onClick = onQuickDevLogin,
                        icon = Icons.Filled.Bolt,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_quick_dev_login_button")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (isSetupMode) {
                    BdsIceBluePanel {
                        Text(
                            text = "První spuštění • Heslo bude bezpečně zahashováno (PBKDF2) a chráněno přes Android Keystore. Při příštím přihlášení lze využít otisk prstu nebo obličej.",
                            style = MaterialTheme.typography.bodySmall,
                            color = BdsNavy
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Uživatelské jméno") },
                    placeholder = { Text(if (isSetupMode) "např. admin" else "Zadejte jméno") },
                    leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_username_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Heslo") },
                    placeholder = { Text(if (isSetupMode) "Minimálně 4 znaky" else "Zadejte heslo") },
                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Filled.VisibilityOff
                                } else {
                                    Icons.Filled.Visibility
                                },
                                contentDescription = if (passwordVisible) "Skrýt heslo" else "Zobrazit heslo"
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = if (isSetupMode) ImeAction.Next else ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (!isSetupMode && lockoutSecondsRemaining <= 0) submitAction()
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_password_input")
                )

                if (isSetupMode) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = { Text("Potvrzení hesla") },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitAction() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_confirm_password_input")
                    )
                } else {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = rememberUsername,
                            onCheckedChange = onRememberUsernameChange
                        )
                        Text(
                            text = "Zapamatovat uživatelské jméno",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = stayLoggedIn,
                            onCheckedChange = onStayLoggedInChange,
                            modifier = Modifier.testTag("auth_stay_logged_in_checkbox")
                        )
                        Text(
                            text = "Zůstat trvale přihlášen (nevyžadovat heslo při startu)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!errorMessage.isNullOrBlank() || lockoutSecondsRemaining > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CoralErrorBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (lockoutSecondsRemaining > 0) {
                                "Příliš mnoho chybných pokusů. Zkuste to za ${lockoutSecondsRemaining} s."
                            } else {
                                errorMessage.orEmpty()
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                BdsPrimaryButton(
                    text = if (isSetupMode) "Vytvořit účet a vstoupit" else "Přihlásit se",
                    onClick = submitAction,
                    icon = Icons.Filled.Lock,
                    enabled = lockoutSecondsRemaining <= 0,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_submit_button")
                )

                if (!isSetupMode && canUseBiometrics) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onTriggerBiometric,
                        enabled = lockoutSecondsRemaining <= 0,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("auth_biometric_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Přihlásit se otiskem / obličejem",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
