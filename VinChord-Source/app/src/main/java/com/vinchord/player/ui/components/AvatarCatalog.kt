package com.vinchord.player.ui.components

import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.annotation.DrawableRes
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.vinchord.player.R
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import dev.chrisbanes.haze.HazeState

enum class AvatarStyleCategory(val label: String) {
    ALL("All"),
    ORIGINALS("Originals"),
    CHIBI("Chibi"),
    PAINTERLY("Painterly"),
    MYTHICAL("Mythical & Sci-Fi"),
    MEME_PETS("Meme Pets")
}

data class BuiltInAvatarOption(
    @DrawableRes val resId: Int,
    val resName: String,
    val label: String,
    val category: AvatarStyleCategory
)

object AvatarCatalog {
    const val BUILTIN_PREFIX = "builtin:"

    /**
     * 30 cohesive editorial digital-art avatars:
     * 16 original VinChord avatars + 14 newly crafted editorial avatars across Chibi, Painterly,
     * Mythical & Sci-Fi, and Meme Pets.
     */
    val options: List<BuiltInAvatarOption> = listOf(
        // 16 Original VinChord Editorial Avatars
        BuiltInAvatarOption(R.drawable.avatar_vinchord_bear, "avatar_vinchord_bear", "Studio Bear", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_cat, "avatar_vinchord_cat", "Vinyl Cat", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_fox, "avatar_vinchord_fox", "Scarf Fox", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_owl, "avatar_vinchord_owl", "Night Owl", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_panda, "avatar_vinchord_panda", "Chill Panda", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_lion, "avatar_vinchord_lion", "Golden Lion", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_shiba, "avatar_vinchord_shiba", "Shiba Scarf", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_redpanda, "avatar_vinchord_redpanda", "Red Panda", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_maya, "avatar_vinchord_maya", "Maya", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_beanie, "avatar_vinchord_beanie", "Leo", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_hana, "avatar_vinchord_hana", "Hana", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_marcus, "avatar_vinchord_marcus", "Marcus", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_priya, "avatar_vinchord_priya", "Priya", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_listener, "avatar_vinchord_listener", "Listener", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_robot, "avatar_vinchord_robot", "Hi-Fi Bot", AvatarStyleCategory.ORIGINALS),
        BuiltInAvatarOption(R.drawable.avatar_vinchord_astro, "avatar_vinchord_astro", "Space Cadet", AvatarStyleCategory.ORIGINALS),

        // Chibi (3)
        BuiltInAvatarOption(R.drawable.avatar_ed_chibi_dj, "avatar_ed_chibi_dj", "Chibi DJ", AvatarStyleCategory.CHIBI),
        BuiltInAvatarOption(R.drawable.avatar_ed_chibi_cozy, "avatar_ed_chibi_cozy", "Cozy Glasses", AvatarStyleCategory.CHIBI),
        BuiltInAvatarOption(R.drawable.avatar_ed_chibi_guitar, "avatar_ed_chibi_guitar", "Indie Guitar", AvatarStyleCategory.CHIBI),

        // Ghibli-Inspired Painterly (3)
        BuiltInAvatarOption(R.drawable.avatar_ed_paint_spirit, "avatar_ed_paint_spirit", "Leaf Spirit", AvatarStyleCategory.PAINTERLY),
        BuiltInAvatarOption(R.drawable.avatar_ed_paint_pilot, "avatar_ed_paint_pilot", "Sky Pilot", AvatarStyleCategory.PAINTERLY),
        BuiltInAvatarOption(R.drawable.avatar_ed_paint_calico, "avatar_ed_paint_calico", "Scarf Calico", AvatarStyleCategory.PAINTERLY),

        // Mythical Creatures, Elves & Aliens (4)
        BuiltInAvatarOption(R.drawable.avatar_ed_myth_elf, "avatar_ed_myth_elf", "Silver Elf", AvatarStyleCategory.MYTHICAL),
        BuiltInAvatarOption(R.drawable.avatar_ed_myth_dragon, "avatar_ed_myth_dragon", "Baby Dragon", AvatarStyleCategory.MYTHICAL),
        BuiltInAvatarOption(R.drawable.avatar_ed_myth_kitsune, "avatar_ed_myth_kitsune", "White Kitsune", AvatarStyleCategory.MYTHICAL),
        BuiltInAvatarOption(R.drawable.avatar_ed_myth_alien, "avatar_ed_myth_alien", "Space Alien", AvatarStyleCategory.MYTHICAL),

        // Meme Cats & Dogs (4)
        BuiltInAvatarOption(R.drawable.avatar_ed_meme_doge, "avatar_ed_meme_doge", "Side-Eye Doge", AvatarStyleCategory.MEME_PETS),
        BuiltInAvatarOption(R.drawable.avatar_ed_meme_smugcat, "avatar_ed_meme_smugcat", "Smug Cat", AvatarStyleCategory.MEME_PETS),
        BuiltInAvatarOption(R.drawable.avatar_ed_meme_vibingcat, "avatar_ed_meme_vibingcat", "Vibing Cat", AvatarStyleCategory.MEME_PETS),
        BuiltInAvatarOption(R.drawable.avatar_ed_meme_blepdog, "avatar_ed_meme_blepdog", "Goofy Blep", AvatarStyleCategory.MEME_PETS)
    )

    private val allByName: Map<String, Int> = options.associate { it.resName to it.resId }

    fun builtInUri(resName: String): String = "$BUILTIN_PREFIX$resName"

    fun isBuiltIn(uri: String): Boolean =
        uri.startsWith(BUILTIN_PREFIX) || uri.startsWith("android.resource://")

    @DrawableRes
    fun resolveBuiltInResId(uri: String): Int? {
        if (uri.isBlank()) return null
        val key = when {
            uri.startsWith(BUILTIN_PREFIX) -> uri.removePrefix(BUILTIN_PREFIX)
            uri.startsWith("android.resource://") -> uri.substringAfterLast('/')
            else -> return null
        }
        return allByName[key] ?: key.toIntOrNull()
    }

    fun resolveCoilModel(uri: String): Any? {
        if (uri.isBlank()) return null
        return resolveBuiltInResId(uri) ?: uri
    }

    fun matchesOption(uri: String, option: BuiltInAvatarOption): Boolean {
        if (uri.isBlank()) return false
        return uri == builtInUri(option.resName) || uri.endsWith("/${option.resName}")
    }
}

@Composable
fun VinylProfileAvatarContent(
    profileAvatarUri: String,
    profileName: String,
    fallbackFontSize: TextUnit = 15.sp,
    fallbackIconSize: Dp = 19.dp,
    modifier: Modifier = Modifier
) {
    val builtInResId = remember(profileAvatarUri) {
        AvatarCatalog.resolveBuiltInResId(profileAvatarUri)
    }
    when {
        builtInResId != null -> {
            Image(
                painter = painterResource(id = builtInResId),
                contentDescription = "Profile",
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize()
            )
        }
        profileAvatarUri.isNotBlank() -> {
            val ctx = LocalContext.current
            val req = remember(profileAvatarUri) {
                ImageRequest.Builder(ctx)
                    .data(profileAvatarUri)
                    .size(256)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = req,
                contentDescription = "Profile",
                contentScale = ContentScale.Crop,
                modifier = modifier.fillMaxSize()
            )
        }
        profileName.isNotBlank() && profileName != "Listener" -> {
            Text(
                text = profileName.take(1).uppercase(),
                fontFamily = LocalVinylFontRoles.current.title,
                fontWeight = FontWeight.Bold,
                fontSize = fallbackFontSize,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        else -> {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = "Profile",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(fallbackIconSize)
            )
        }
    }
}

/**
 * Frosted-theme In-App Avatar Picker with style filter chips and Gallery upload.
 * Uses a high-legibility frosted Ivory/Dark/AMOLED backdrop so underlying profile text never bleeds through.
 */
@Composable
fun VinylAvatarPickerDialog(
    currentAvatarUri: String,
    hazeState: HazeState? = null,
    onSelectBuiltIn: (String) -> Unit,
    onPickFromGallery: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalVinylDynamicAccent.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var selectedCategory by remember { mutableStateOf(AvatarStyleCategory.ALL) }
    val visibleAvatars = remember(selectedCategory) {
        if (selectedCategory == AvatarStyleCategory.ALL) AvatarCatalog.options
        else AvatarCatalog.options.filter { it.category == selectedCategory }
    }

    val cardShape = RoundedCornerShape(26.dp)
    val effectiveHaze = hazeState ?: LocalQuietGlassHazeState.current
    val frostedTint = if (isDark) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
    } else {
        MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
    }
    val frostedFallback = if (isDark) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
    } else {
        MaterialTheme.colorScheme.background.copy(alpha = 0.96f)
    }
    val borderColor = if (isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.Black.copy(alpha = 0.10f)
    }

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(600f)
            .background(Color.Black.copy(alpha = if (isDark) 0.56f else 0.34f))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        QuietGlassSurface(
            shape = cardShape,
            hazeState = effectiveHaze,
            blurRadius = 26.dp,
            tintColor = frostedTint,
            fallbackColor = frostedFallback,
            borderColor = borderColor,
            borderWidth = 1.dp,
            shadowElevation = 18.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {}
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Choose Avatar",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "30 illustrated avatars or your own photo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                // Custom gallery photo option
                Surface(
                    onClick = {
                        onDismiss()
                        onPickFromGallery()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoLibrary,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Choose from Gallery",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Use any photo from your device",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Style filter chips (in-app editor only)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AvatarStyleCategory.entries.forEach { cat ->
                        val active = selectedCategory == cat
                        FilterChip(
                            selected = active,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.18f),
                                selectedLabelColor = accent
                            )
                        )
                    }
                }

                LazyVerticalGrid(
                    flingBehavior = rememberAppleFling(),
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 370.dp)
                ) {
                    items(visibleAvatars, key = { it.resName }) { option ->
                        val isSelected = AvatarCatalog.matchesOption(currentAvatarUri, option)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectBuiltIn(AvatarCatalog.builtInUri(option.resName))
                                    onDismiss()
                                }
                                .padding(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = option.resId),
                                    contentDescription = option.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(2.dp)
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(accent),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                color = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
