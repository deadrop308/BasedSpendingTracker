package com.vlad.basedspendingtracker.ui.screens

import com.vlad.basedspendingtracker.ui.theme.Dimens
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vlad.basedspendingtracker.R
import com.vlad.basedspendingtracker.ui.components.ScreenTopBar
import com.vlad.basedspendingtracker.ui.IconHelper
import com.vlad.basedspendingtracker.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCategoryScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    var categoryName by rememberSaveable { mutableStateOf("") }
    var selectedIcon by rememberSaveable { mutableStateOf("category") }
    var showError by remember { mutableStateOf(false) }

    // Includes the keyboard, so the Add button stays visible while typing the name
    Scaffold(
        contentWindowInsets = formWindowInsets(),
        topBar = {
            ScreenTopBar(title = stringResource(R.string.add_category_title), onNavigateBack = onNavigateBack)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = Dimens.ScreenHorizontal, vertical = Dimens.ScreenTop)
        ) {
            Text(
                text = stringResource(R.string.create_category_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Category name field
            OutlinedTextField(
                value = categoryName,
                onValueChange = {
                    categoryName = it
                    showError = false
                },
                label = { Text(stringResource(R.string.category_name_label)) },
                isError = showError,
                supportingText = if (showError) {
                    { Text(stringResource(R.string.error_category_name)) }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Icon selection
            Text(
                text = stringResource(R.string.select_icon_label),
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Icon grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                items(IconHelper.availableIcons) { iconName ->
                    val isSelected = selectedIcon == iconName

                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .border(
                                width = 2.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = MaterialTheme.shapes.medium
                            )
                            .clickable { selectedIcon = iconName }
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = IconHelper.getIconByName(iconName),
                            contentDescription = iconName,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Preview
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = IconHelper.getIconByName(selectedIcon),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = categoryName.ifEmpty { stringResource(R.string.preview_placeholder) },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Add button
            Button(
                onClick = {
                    if (categoryName.isNotBlank()) {
                        viewModel.addCategory(name = categoryName, isCustom = true, iconName = selectedIcon)
                        onNavigateBack()
                    } else {
                        showError = true
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Text(stringResource(R.string.add_category_button))
            }
        }
    }
}