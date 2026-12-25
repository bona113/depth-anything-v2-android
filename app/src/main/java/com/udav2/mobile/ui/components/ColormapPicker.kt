package com.udav2.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.udav2.mobile.model.ColormapInfo
import com.udav2.mobile.ui.theme.StudioBorder
import com.udav2.mobile.ui.theme.StudioSurface
import com.udav2.mobile.ui.theme.StudioSurfaceElevated
import com.udav2.mobile.ui.theme.StudioTextPrimary
import com.udav2.mobile.ui.theme.StudioTextSecondary
import com.udav2.mobile.ui.theme.UdavOrange
import com.udav2.mobile.ui.theme.UdavTeal

@Composable
fun ColormapStrip(
    defaultColormaps: List<ColormapInfo>,
    selectedColormap: ColormapInfo,
    totalCount: Int,
    onSelect: (ColormapInfo) -> Unit,
    onOpenAllSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = null,
                    tint = UdavOrange,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Colormap: ${selectedColormap.name}",
                    color = StudioTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "Browse all $totalCount ▸",
                color = UdavTeal,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenAllSheet)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp)
        ) {
            items(defaultColormaps, key = { it.index }) { cmap ->
                val isSelected = cmap.index == selectedColormap.index
                ColormapSwatchCard(
                    colormap = cmap,
                    isSelected = isSelected,
                    onClick = { onSelect(cmap) },
                    modifier = Modifier.width(86.dp)
                )
            }
        }
    }
}

@Composable
fun ColormapSwatchCard(
    colormap: ColormapInfo,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gradientColors = remember(colormap.previewStops) {
        colormap.previewStops.map { Color(0xFF000000 or it.toLong()) }
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) Color(0xFF281C1C) else StudioSurfaceElevated)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) UdavOrange else StudioBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Brush.horizontalGradient(gradientColors))
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = colormap.name,
            color = if (isSelected) Color.White else StudioTextSecondary,
            fontSize = 11.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColormapPickerSheet(
    allColormaps: List<ColormapInfo>,
    defaultColormaps: List<ColormapInfo>,
    selectedColormap: ColormapInfo,
    onSelect: (ColormapInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showFullList by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }

    val baseList = if (showFullList) allColormaps else defaultColormaps
    val filtered = remember(baseList, searchQuery) {
        if (searchQuery.isBlank()) baseList
        else baseList.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface,
        contentColor = StudioTextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Color Map Palettes (${allColormaps.size})",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = StudioTextPrimary
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = StudioTextSecondary)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !showFullList,
                    onClick = { showFullList = false },
                    label = { Text("Default (${defaultColormaps.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = UdavOrange,
                        selectedLabelColor = Color.White
                    )
                )
                FilterChip(
                    selected = showFullList,
                    onClick = { showFullList = true },
                    label = { Text("Full (${allColormaps.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = UdavOrange,
                        selectedLabelColor = Color.White
                    )
                )
            }

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search colormaps (e.g. turbo, inferno, Spectral...)") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = UdavOrange,
                    unfocusedBorderColor = StudioBorder,
                    focusedContainerColor = StudioSurfaceElevated,
                    unfocusedContainerColor = StudioSurfaceElevated
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 440.dp)
            ) {
                items(filtered, key = { it.index }) { cmap ->
                    ColormapSwatchCard(
                        colormap = cmap,
                        isSelected = cmap.index == selectedColormap.index,
                        onClick = {
                            onSelect(cmap)
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}
