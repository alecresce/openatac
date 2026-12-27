package it.atacmerda.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import it.atacmerda.app.ui.theme.motionTween
import it.atacmerda.app.data.Arrival
import it.atacmerda.app.data.ArrivalStatus
import it.atacmerda.app.data.Formatters
import it.atacmerda.app.ui.theme.BrandGold
import it.atacmerda.app.ui.theme.LocalIsDemoData
import it.atacmerda.app.ui.theme.GpsGreen
import kotlin.math.roundToInt

@Composable
fun LineBadge(
    code: String,
    color: Long,
    onColor: Long = 0xFFFFFFFF,
    modifier: Modifier = Modifier,
    height: Dp = 28.dp,
    fontSize: Int = 13,
) {
    val minWidth = height + if (code.length > 2) 10.dp else 6.dp
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = minWidth, minHeight = height)
            .clip(RoundedCornerShape(height * 0.32f))
            .background(Color(color))
            .padding(horizontal = if (code.length == 1) 9.dp else 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = code,
            color = Color(onColor),
            fontWeight = FontWeight.Black,
            fontSize = fontSize.sp,
            maxLines = 1,
            softWrap = false,
            letterSpacing = (-0.2).sp,
        )
    }
}

@Composable
fun StatusBadge(
    status: ArrivalStatus,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val container: Color
    val content: Color
    val dot: Color
    when (status) {
        ArrivalStatus.GPS -> {
            container = MaterialTheme.colorScheme.tertiaryContainer
            content = MaterialTheme.colorScheme.onTertiaryContainer
            dot = GpsGreen
        }
        ArrivalStatus.ESTIMATED -> {
            container = MaterialTheme.colorScheme.secondaryContainer
            content = MaterialTheme.colorScheme.onSecondaryContainer
            dot = MaterialTheme.colorScheme.secondary
        }
        ArrivalStatus.SCHEDULED -> {
            container = MaterialTheme.colorScheme.surfaceVariant
            content = MaterialTheme.colorScheme.onSurfaceVariant
            dot = MaterialTheme.colorScheme.outline
        }
    }
    val animatedContainer by animateColorAsState(container, motionTween(220), label = "status-bg")
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(animatedContainer)
            .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 2.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .size(if (compact) 5.dp else 6.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
fun DemoChip(modifier: Modifier = Modifier) {
    val isDemo = LocalIsDemoData.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (isDemo) BrandGold else Color(0xFF12805C))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = if (isDemo) "DEMO" else "LIVE",
            style = MaterialTheme.typography.labelSmall,
            color = if (isDemo) Color(0xFF2B1D00) else Color.White,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
        )
    }
}

@Composable
fun FavoriteButton(
    isFavorite: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = if (isFavorite) "Rimuovi dai preferiti" else "Aggiungi ai preferiti",
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 1.22f else 1f,
        animationSpec = spring(dampingRatio = 0.38f, stiffness = 650f),
        label = "favorite-scale",
    )
    IconToggleButton(
        checked = isFavorite,
        onCheckedChange = { onToggle() },
        interactionSource = interaction,
        modifier = modifier.semantics { this.contentDescription = contentDescription },
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            contentDescription = null,
            tint = if (isFavorite) BrandGold else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(26.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    rotationZ = if (isFavorite) 8f else 0f
                },
        )
    }
}

@Composable
fun ArrivalRow(
    arrival: Arrival,
    modifier: Modifier = Modifier,
    showLineName: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val clickModifier = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    } else Modifier
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(clickModifier)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineBadge(code = arrival.lineCode, color = arrival.lineColor)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (showLineName) arrival.lineName else "Direzione ${arrival.headsign}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Dir. ${arrival.headsign}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AnimatedEta(
                etaSeconds = arrival.etaSeconds,
                compact = false,
                style = MaterialTheme.typography.titleMedium,
            )
            AnimatedContent(
                targetState = arrival.status to arrival.updatedAgoSeconds / 10,
                transitionSpec = {
                    (fadeIn(motionTween(220)) + scaleIn(motionTween(220), initialScale = 0.88f)) togetherWith
                        (fadeOut(motionTween(140)) + scaleOut(motionTween(140), targetScale = 0.92f))
                },
                label = "status",
            ) { (status, _) ->
                StatusBadge(status = status, compact = true)
            }
        }
    }
}

/**
 * Animated ETA: only the numeric part rolls/fades, while the unit ("min", "h")
 * stays still next to it.
 */
@Composable
fun AnimatedEta(
    etaSeconds: Int,
    compact: Boolean,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val parts = remember(etaSeconds, compact) { Formatters.etaParts(etaSeconds, compact) }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = parts.value,
            transitionSpec = {
                (slideInVertically(motionTween(180)) { it / 2 } + fadeIn(motionTween(180))) togetherWith
                    (slideOutVertically(motionTween(140)) { -it / 2 } + fadeOut(motionTween(120)))
            },
            label = "eta-number",
        ) { value ->
            Text(
                text = value,
                style = style,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (parts.suffix.isNotEmpty()) {
            Text(
                text = parts.suffix,
                style = style,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.2.sp,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun InfoButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Rounded.Info, contentDescription = "Informazioni sull'app", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun InfoDialog(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "ATAC merda",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    DemoChip()
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "App non ufficiale, senza alcun legame con ATAC o Roma Servizi per la Mobilità. Linee, fermate e orari arrivano dal feed GTFS aperto di Roma Mobilità; arrivi e veicoli in tempo reale dai feed GTFS-RT ufficiali (flotta ATAC). I dati possono essere incompleti o in ritardo: verifica sempre il servizio reale. In modalità demo tutto è simulato in locale.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Mappe: © OpenStreetMap contributors · tile vettoriali OpenFreeMap. Il nome è ironico, l'app è un progetto dimostrativo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(18.dp))
                Button(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("Ho capito")
                }
            }
        }
    }
}

@Composable
fun PrimaryCta(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(54.dp),
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 24.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun SoftDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    )
}
