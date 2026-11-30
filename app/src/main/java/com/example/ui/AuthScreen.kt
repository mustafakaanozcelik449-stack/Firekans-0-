package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.filled.Public
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import com.example.data.GoogleAuthHelper
import com.example.R
import com.example.ui.theme.AlarmCrimson
import com.example.ui.theme.BioAmber
import com.example.ui.theme.BunkerBorder
import com.example.ui.theme.BunkerSteel
import com.example.ui.theme.ObsidianBunker
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.TelemetryMuted
import androidx.compose.runtime.rememberCoroutineScope

@Composable
fun AuthScreen(
  authError: String?,
  authBusy: Boolean,
  onClearError: () -> Unit,
  onLogin: (String, String) -> Unit,
  onRegister: (String, String, String) -> Unit,
  onContinueAsGuest: () -> Unit,
  onGoogleSignInSuccess: () -> Unit = {},
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { runCatching { CredentialManager.create(context) }.getOrNull() }
  var googleLoading by remember { mutableStateOf(false) }
  var googleError by remember { mutableStateOf<String?>(null) }

  var isRegisterTab by remember { mutableStateOf(false) }
  var username by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  var confirmPassword by remember { mutableStateOf("") }
  var showPassword by remember { mutableStateOf(false) }

  val infiniteTransition = rememberInfiniteTransition(label = "authPulse")
  val recAlpha by
    infiniteTransition.animateFloat(
      initialValue = 1f,
      targetValue = 0.25f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(900, easing = LinearEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "authRec",
    )

  Box(modifier = Modifier.fillMaxSize().background(ObsidianBunker)) {
    Image(
      painter = painterResource(id = R.drawable.img_lobby_station),
      contentDescription = "Karantina İstasyonu Giriş",
      modifier = Modifier.fillMaxSize().alpha(0.32f),
      contentScale = ContentScale.Crop,
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
      drawRect(
        brush =
          Brush.horizontalGradient(
            colors =
              listOf(
                ObsidianBunker.copy(alpha = 0.92f),
                ObsidianBunker.copy(alpha = 0.68f),
                ObsidianBunker.copy(alpha = 0.94f),
              )
          )
      )
      var y = 0f
      while (y < size.height) {
        drawLine(
          color = Color.Black.copy(alpha = 0.24f),
          start = Offset(0f, y),
          end = Offset(size.width, y),
          strokeWidth = 1.5f,
        )
        y += 6f
      }
    }

    BoxWithConstraints(
      modifier =
        Modifier.fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding()
          .padding(horizontal = 22.dp, vertical = 14.dp)
    ) {
      val isWide = maxWidth >= 560.dp

      val formContent: @Composable () -> Unit = {
        Card(
          colors = CardDefaults.cardColors(containerColor = BunkerSteel.copy(alpha = 0.94f)),
          border = BorderStroke(1.dp, BunkerBorder),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
              onClick = {
                googleError = null
                onClearError()
                googleLoading = true
                GoogleAuthHelper.onGoogleSignInClicked(
                  context = context,
                  credentialManager = credentialManager,
                  onAuthSuccess = {
                    googleLoading = false
                    onGoogleSignInSuccess()
                  },
                  onAuthError = { msg ->
                    googleLoading = false
                    googleError = msg
                  },
                  scope = scope,
                  onAuthCancelled = { googleLoading = false },
                )
              },
              enabled = !googleLoading && !authBusy,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = PhosphorGreen,
                  contentColor = ObsidianBunker,
                ),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("google_sign_in_button"),
            ) {
              if (googleLoading) {
                CircularProgressIndicator(
                  color = ObsidianBunker,
                  strokeWidth = 2.5.dp,
                  modifier = Modifier.size(20.dp),
                )
              } else {
                Icon(
                  imageVector = Icons.Default.Public,
                  contentDescription = null,
                  modifier = Modifier.size(19.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                  text = "GOOGLE İLE GİRİŞ YAP (İNTERNET EŞLEŞMESİ)",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                )
              }
            }

            // Segmented Login / Register Switch
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .background(ObsidianBunker.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                  .border(1.dp, BunkerBorder, RoundedCornerShape(10.dp))
                  .padding(4.dp),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              AuthTabChip(
                text = "GİRİŞ YAP",
                selected = !isRegisterTab,
                accent = PhosphorGreen,
                modifier = Modifier.weight(1f).testTag("auth_tab_login"),
                onClick = {
                  isRegisterTab = false
                  onClearError()
                },
              )
              AuthTabChip(
                text = "KAYIT OL",
                selected = isRegisterTab,
                accent = BioAmber,
                modifier = Modifier.weight(1f).testTag("auth_tab_register"),
                onClick = {
                  isRegisterTab = true
                  onClearError()
                },
              )
            }

            OutlinedTextField(
              value = username,
              onValueChange = {
                username = it.take(16)
                onClearError()
              },
              label = { Text("Kullanıcı Adı") },
              leadingIcon = {
                Icon(Icons.Default.Person, contentDescription = null, tint = PhosphorGreen)
              },
              singleLine = true,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
              colors =
                OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = PhosphorGreen,
                  unfocusedBorderColor = BunkerBorder,
                  focusedLabelColor = PhosphorGreen,
                ),
              modifier = Modifier.fillMaxWidth().testTag("auth_username_input"),
            )

            OutlinedTextField(
              value = password,
              onValueChange = {
                password = it.take(32)
                onClearError()
              },
              label = { Text("Şifre (en az 4 karakter)") },
              leadingIcon = {
                Icon(Icons.Default.Lock, contentDescription = null, tint = BioAmber)
              },
              trailingIcon = {
                IconButton(onClick = { showPassword = !showPassword }) {
                  Icon(
                    imageVector =
                      if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = if (showPassword) "Şifreyi Gizle" else "Şifreyi Göster",
                    tint = TelemetryMuted,
                  )
                }
              },
              singleLine = true,
              visualTransformation =
                if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
              keyboardOptions =
                KeyboardOptions(
                  keyboardType = KeyboardType.Password,
                  imeAction = if (isRegisterTab) ImeAction.Next else ImeAction.Done,
                ),
              keyboardActions =
                KeyboardActions(
                  onDone = {
                    if (!isRegisterTab && !authBusy) onLogin(username, password)
                  }
                ),
              colors =
                OutlinedTextFieldDefaults.colors(
                  focusedBorderColor = BioAmber,
                  unfocusedBorderColor = BunkerBorder,
                  focusedLabelColor = BioAmber,
                ),
              modifier = Modifier.fillMaxWidth().testTag("auth_password_input"),
            )

            AnimatedVisibility(visible = isRegisterTab) {
              OutlinedTextField(
                value = confirmPassword,
                onValueChange = {
                  confirmPassword = it.take(32)
                  onClearError()
                },
                label = { Text("Şifre (Tekrar)") },
                leadingIcon = {
                  Icon(Icons.Default.PersonAdd, contentDescription = null, tint = BioAmber)
                },
                singleLine = true,
                visualTransformation =
                  if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions =
                  KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions =
                  KeyboardActions(
                    onDone = { if (!authBusy) onRegister(username, password, confirmPassword) }
                  ),
                colors =
                  OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = BioAmber,
                    unfocusedBorderColor = BunkerBorder,
                    focusedLabelColor = BioAmber,
                  ),
                modifier = Modifier.fillMaxWidth().testTag("auth_confirm_password_input"),
              )
            }

            val visibleAuthError = googleError ?: authError
            visibleAuthError?.let { msg ->
              Surface(
                color = AlarmCrimson.copy(alpha = 0.14f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, AlarmCrimson.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth().testTag("auth_error_banner"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = AlarmCrimson,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                  )
                }
              }
            }

            Button(
              onClick = {
                if (isRegisterTab) {
                  onRegister(username, password, confirmPassword)
                } else {
                  onLogin(username, password)
                }
              },
              enabled = !authBusy,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = if (isRegisterTab) BioAmber else PhosphorGreen,
                  contentColor = ObsidianBunker,
                ),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_submit_button"),
            ) {
              if (authBusy) {
                CircularProgressIndicator(
                  color = ObsidianBunker,
                  strokeWidth = 2.5.dp,
                  modifier = Modifier.size(20.dp),
                )
              } else {
                Text(
                  text = if (isRegisterTab) "HESAP OLUŞTUR VE GİR" else "TERMİNALE GİRİŞ YAP",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.Center,
            ) {
              TextButton(
                onClick = onContinueAsGuest,
                modifier = Modifier.height(48.dp).testTag("auth_guest_button"),
              ) {
                Text(
                  text = "Hesapsız Misafir Olarak Devam Et",
                  style = MaterialTheme.typography.labelMedium,
                  color = TelemetryMuted,
                )
              }
            }
          }
        }
      }

      if (isWide) {
        Row(
          modifier = Modifier.fillMaxSize(),
          horizontalArrangement = Arrangement.spacedBy(20.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(
            modifier = Modifier.weight(0.43f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(
                modifier =
                  Modifier.size(9.dp)
                    .alpha(recAlpha)
                    .background(AlarmCrimson, shape = CircleShape)
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = "REC ● OPERATÖR KİMLİK DOĞRULAMA",
                style = MaterialTheme.typography.labelSmall,
                color = AlarmCrimson,
              )
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = null,
                tint = PhosphorGreen,
                modifier = Modifier.size(32.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = "FREKANS-0: YANKI",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
              )
            }
            Spacer(Modifier.height(6.dp))
            Text(
              text =
                "Kullanıcı adın ve şifrenle giriş yap; kaçış rekorların ve 'kaldığın yerden devam et' kayıtların hesabına özel saklansın.",
              style = MaterialTheme.typography.bodyMedium,
              color = TelemetryMuted,
            )
            Spacer(Modifier.height(14.dp))
            Box(
              modifier =
                Modifier.fillMaxWidth()
                  .height(110.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .border(1.dp, PhosphorGreen.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            ) {
              Image(
                painter = painterResource(id = R.drawable.img_lobby_station),
                contentDescription = "Karantina İstasyonu",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
              Surface(
                color = ObsidianBunker.copy(alpha = 0.80f),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
              ) {
                Text(
                  text = "KARANTİNA TERMİNALİ // ÇEVRİMDIŞI KASA",
                  style = MaterialTheme.typography.labelSmall,
                  color = PhosphorGreen,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }

          Column(
            modifier = Modifier.weight(0.57f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
          ) {
            formContent()
          }
        }
      } else {
        Column(
          modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = "FREKANS-0: YANKI",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
          )
          formContent()
        }
      }
    }
  }
}

@Composable
private fun AuthTabChip(
  text: String,
  selected: Boolean,
  accent: Color,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    color = if (selected) accent.copy(alpha = 0.18f) else Color.Transparent,
    shape = RoundedCornerShape(8.dp),
    border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.7f)) else null,
    modifier = modifier.height(48.dp),
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = if (selected) accent else TelemetryMuted,
      )
    }
  }
}
