package com.openupnp.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openupnp.app.R
import com.openupnp.app.data.AccentMode
import com.openupnp.app.data.AppSettings
import com.openupnp.app.data.HexColorValidator
import com.openupnp.app.ui.theme.LocalDlnaColors
import com.openupnp.app.ui.theme.gradientCard
import com.openupnp.core.model.DlnaDefaults
import com.openupnp.core.model.PortValidationResult
import com.openupnp.core.model.PortValidator

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    isBatteryExempt: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        friendlyName: String,
        port: Int,
        includeSubfolders: Boolean,
        disableActivationVibration: Boolean,
        accentMode: AccentMode,
        customAccentHex: String,
    ) -> Unit,
    onOpenBatteryOptimization: () -> Unit,
) {
    val extendedColors = LocalDlnaColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var friendlyName by rememberSaveable(settings.friendlyName) {
        mutableStateOf(settings.friendlyName)
    }
    var portInput by rememberSaveable(settings.httpPort) {
        mutableStateOf(settings.httpPort.toString())
    }
    var includeSubfolders by rememberSaveable(settings.includeSubfolders) {
        mutableStateOf(settings.includeSubfolders)
    }
    var disableActivationVibration by rememberSaveable(settings.disableActivationVibration) {
        mutableStateOf(settings.disableActivationVibration)
    }
    var dynamicColors by rememberSaveable(settings.accentMode) {
        mutableStateOf(settings.accentMode == AccentMode.MONET)
    }
    var hexInput by rememberSaveable(settings.accentMode, settings.customAccentHex) {
        mutableStateOf(if (settings.accentMode == AccentMode.HEX) settings.customAccentHex else "")
    }

    val portValidation = PortValidator.validate(portInput)
    val portErrorText = when (portValidation) {
        is PortValidationResult.Valid -> null
        PortValidationResult.Empty -> stringResource(R.string.settings_port_error_empty)
        PortValidationResult.NotANumber -> stringResource(R.string.settings_port_error_number)
        is PortValidationResult.OutOfRange -> stringResource(
            R.string.settings_port_error_range,
            DlnaDefaults.MIN_PORT,
            DlnaDefaults.MAX_PORT,
        )
    }

    val trimmedHex = hexInput.trim()
    val isMonoSelected = trimmedHex.isEmpty()
    val normalizedHex = HexColorValidator.normalize(trimmedHex)
    val isHexValid = isMonoSelected || HexColorValidator.isValid(normalizedHex)
    val previewArgb = if (!isMonoSelected && isHexValid) {
        HexColorValidator.parseArgbOrNull(normalizedHex)
    } else {
        null
    }

    val canSave = portValidation is PortValidationResult.Valid && (dynamicColors || isHexValid)

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = extendedColors.accentSolid,
        unfocusedBorderColor = extendedColors.fieldBorder,
        focusedLabelColor = extendedColors.accentText,
        unfocusedLabelColor = extendedColors.textSecondary,
        focusedContainerColor = extendedColors.fieldBg,
        unfocusedContainerColor = extendedColors.fieldBg,
        focusedTextColor = extendedColors.textPrimary,
        unfocusedTextColor = extendedColors.textPrimary,
        cursorColor = extendedColors.accentSolid,
        errorBorderColor = extendedColors.stopAccent,
        errorLabelColor = extendedColors.stopAccent,
        errorSupportingTextColor = extendedColors.stopAccent,
    )

    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = extendedColors.onAccent,
        checkedTrackColor = extendedColors.accentSolid,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = extendedColors.switchOffThumb,
        uncheckedTrackColor = extendedColors.switchOffTrack,
        uncheckedBorderColor = extendedColors.switchOffBorder,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = Color.Transparent,
        contentColor = extendedColors.textPrimary,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(extendedColors.sheetGrad)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Drag handle + title (no close button, no Preto/Branco switcher)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 6.dp, start = 20.dp, end = 20.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(40.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(extendedColors.sheetHandle),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                    ),
                    color = extendedColors.textPrimary,
                )
            }

            // Scrollable fields
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(
                    value = friendlyName,
                    onValueChange = { friendlyName = it.take(40) },
                    label = { Text(stringResource(R.string.settings_friendly_name_label)) },
                    placeholder = { Text(DlnaDefaults.FRIENDLY_NAME) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = portInput,
                    onValueChange = { next -> portInput = next.filter { it.isDigit() }.take(5) },
                    label = { Text(stringResource(R.string.settings_port_label)) },
                    isError = portErrorText != null,
                    supportingText = {
                        Text(
                            text = portErrorText ?: stringResource(
                                R.string.settings_port_hint,
                                DlnaDefaults.MIN_PORT,
                                DlnaDefaults.MAX_PORT,
                            ),
                            color = if (portErrorText != null) extendedColors.stopAccent else extendedColors.textMuted,
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Subfolders toggle card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .gradientCard(
                            brush = extendedColors.cardGrad,
                            borderColor = extendedColors.cardBorder,
                            shape = RoundedCornerShape(18.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_subfolders_title),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = extendedColors.textPrimary,
                        )
                        Text(
                            text = stringResource(R.string.settings_subfolders_subtitle),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = extendedColors.textSecondary,
                        )
                    }
                    Switch(
                        checked = includeSubfolders,
                        onCheckedChange = { includeSubfolders = it },
                        colors = switchColors,
                    )
                }

                // Disable activation vibration toggle card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .gradientCard(
                            brush = extendedColors.cardGrad,
                            borderColor = extendedColors.cardBorder,
                            shape = RoundedCornerShape(18.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_disable_vibration_title),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = extendedColors.textPrimary,
                        )
                        Text(
                            text = stringResource(R.string.settings_disable_vibration_subtitle),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = extendedColors.textSecondary,
                        )
                    }
                    Switch(
                        checked = disableActivationVibration,
                        onCheckedChange = { disableActivationVibration = it },
                        colors = switchColors,
                    )
                }

                // Appearance card (Monet / Mono / Hex)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .gradientCard(
                            brush = extendedColors.cardGrad,
                            borderColor = extendedColors.cardBorder,
                            shape = RoundedCornerShape(18.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_dynamic_colors_title),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = extendedColors.textPrimary,
                            )
                            Text(
                                text = stringResource(R.string.settings_dynamic_colors_subtitle),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = extendedColors.textSecondary,
                            )
                        }
                        Switch(
                            checked = dynamicColors,
                            onCheckedChange = { dynamicColors = it },
                            colors = switchColors,
                        )
                    }

                    AnimatedVisibility(visible = !dynamicColors) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HorizontalDivider(color = extendedColors.divider)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_accent_hex_title),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.sp,
                                    ),
                                    color = extendedColors.textPrimary,
                                )

                                val pillShape = RoundedCornerShape(50)
                                Box(
                                    modifier = Modifier
                                        .clip(pillShape)
                                        .then(
                                            if (isMonoSelected) {
                                                Modifier.background(extendedColors.accentGrad, pillShape)
                                            } else {
                                                Modifier
                                                    .background(extendedColors.innerGrad, pillShape)
                                                    .border(1.dp, extendedColors.innerBorder, pillShape)
                                            },
                                        )
                                        .clickable { hexInput = "" }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_accent_mono_button),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = if (isMonoSelected) {
                                            extendedColors.onAccent
                                        } else {
                                            extendedColors.textSecondary
                                        },
                                    )
                                }
                            }

                            val dotColor = when {
                                previewArgb != null -> Color(previewArgb)
                                isMonoSelected -> if (extendedColors.isDark) Color(0xFFD8D8E2) else Color(0xFF222228)
                                else -> Color.Transparent
                            }

                            OutlinedTextField(
                                value = hexInput,
                                onValueChange = { next ->
                                    hexInput = next.filter { it == '#' || it.isLetterOrDigit() }.take(7).uppercase()
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.settings_accent_hex_placeholder),
                                        fontFamily = FontFamily.Monospace,
                                    )
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(dotColor, CircleShape)
                                            .border(1.dp, extendedColors.fieldBorder, CircleShape),
                                    )
                                },
                                isError = !isHexValid,
                                supportingText = {
                                    val helperText = when {
                                        isMonoSelected -> stringResource(R.string.settings_accent_hex_helper_mono)
                                        isHexValid -> stringResource(
                                            R.string.settings_accent_hex_helper_valid,
                                            normalizedHex,
                                        )
                                        else -> stringResource(R.string.settings_accent_hex_helper_invalid)
                                    }
                                    val helperColor = when {
                                        isMonoSelected -> extendedColors.textMuted
                                        isHexValid -> extendedColors.textSecondary
                                        else -> extendedColors.stopAccent
                                    }
                                    Text(text = helperText, color = helperColor)
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                shape = RoundedCornerShape(13.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // Amber battery optimization card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .gradientCard(
                            brush = extendedColors.amberGrad,
                            borderColor = extendedColors.amberBorder,
                            shape = RoundedCornerShape(18.dp),
                        )
                        .padding(14.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = extendedColors.amberIcon,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(20.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_battery_title),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = extendedColors.amberTitle,
                        )
                        Text(
                            text = if (isBatteryExempt) {
                                stringResource(R.string.settings_battery_notice_exempt)
                            } else {
                                stringResource(R.string.settings_battery_notice)
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            ),
                            color = extendedColors.amberText,
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .border(1.dp, extendedColors.amberBtnBorder, RoundedCornerShape(50))
                                .clickable(onClick = onOpenBatteryOptimization)
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = if (isBatteryExempt) {
                                    stringResource(R.string.settings_battery_action_exempt)
                                } else {
                                    stringResource(R.string.settings_battery_action)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = extendedColors.amberBtnText,
                            )
                        }
                    }
                }
            }

            // Fixed footer with divider: Restore defaults | Save
            HorizontalDivider(color = extendedColors.divider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.settings_reset_defaults),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp,
                    ),
                    color = extendedColors.accentText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            friendlyName = DlnaDefaults.FRIENDLY_NAME
                            portInput = DlnaDefaults.HTTP_PORT.toString()
                            includeSubfolders = DlnaDefaults.INCLUDE_SUBFOLDERS
                            disableActivationVibration = false
                            dynamicColors = false
                            hexInput = ""
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )

                Box(
                    modifier = Modifier
                        .alpha(if (canSave) 1f else 0.42f)
                        .clip(RoundedCornerShape(50))
                        .background(extendedColors.accentGrad, RoundedCornerShape(50))
                        .clickable(enabled = canSave) {
                            val validPort = (portValidation as? PortValidationResult.Valid)?.port ?: return@clickable
                            val nextMode = when {
                                dynamicColors -> AccentMode.MONET
                                isMonoSelected -> AccentMode.MONO
                                else -> AccentMode.HEX
                            }
                            val nextHex = if (nextMode == AccentMode.HEX) normalizedHex else ""
                            onSave(
                                friendlyName.trim().ifEmpty { DlnaDefaults.FRIENDLY_NAME },
                                validPort,
                                includeSubfolders,
                                disableActivationVibration,
                                nextMode,
                                nextHex,
                            )
                            onDismiss()
                        }
                        .padding(horizontal = 32.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.action_save),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.sp,
                        ),
                        color = extendedColors.onAccent,
                    )
                }
            }
        }
    }
}
