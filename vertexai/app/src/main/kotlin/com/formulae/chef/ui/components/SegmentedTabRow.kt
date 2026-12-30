package com.formulae.chef.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.formulae.chef.ui.theme.AppTypography
import com.formulae.chef.ui.theme.GenerativeAISample
import com.formulae.chef.ui.theme.Terracotta100
import com.formulae.chef.ui.theme.Terracotta800
import com.formulae.chef.ui.theme.TextPrimary
import com.formulae.chef.ui.theme.White

@Composable
fun SegmentedTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Terracotta100)
            .padding(horizontal = 4.dp)
            .selectableGroup()
    ) {
        tabs.forEachIndexed { index, tab ->
            val isSelected = index == selectedIndex
            // The touch target fills the row's height; the pill is drawn 4 dp inside it.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onTabSelected(index) })
                    .padding(vertical = 4.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isSelected) White else Color.Transparent)
                        .padding(vertical = 8.dp)
                ) {
                    val style = AppTypography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontStyle = FontStyle.Italic,
                        color = if (isSelected) Terracotta800 else TextPrimary,
                        lineHeight = TextUnit.Unspecified
                    )
                    // Shrinks at large font sizes, so that a word is never broken in two.
                    Text(
                        text = tab,
                        style = style,
                        textAlign = TextAlign.Center,
                        maxLines = tab.split(" ").size,
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize)
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFFFFDFC)
@Composable
private fun SegmentedTabRowPreview() {
    GenerativeAISample {
        SegmentedTabRow(
            tabs = listOf("Saved", "Community"),
            selectedIndex = 0,
            onTabSelected = {},
            modifier = Modifier.padding(16.dp)
        )
    }
}
