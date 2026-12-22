package com.vlad.basedspendingtracker.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

object IconHelper {
    fun getIconByName(name: String): ImageVector {
        return when (name.lowercase()) {
            "home" -> Icons.Default.Home
            "medical_services" -> Icons.Default.MedicalServices
            "shopping_cart" -> Icons.Default.ShoppingCart
            "sports_esports" -> Icons.Default.SportsEsports
            "restaurant" -> Icons.Default.Restaurant
            "movie" -> Icons.Default.Movie
            "category" -> Icons.Default.Category
            "work" -> Icons.Default.Work
            "school" -> Icons.Default.School
            "directions_car" -> Icons.Default.DirectionsCar
            "flight" -> Icons.Default.Flight
            "fitness_center" -> Icons.Default.FitnessCenter
            "pets" -> Icons.Default.Pets
            "phone" -> Icons.Default.Phone
            "computer" -> Icons.Default.Computer
            "shopping_bag" -> Icons.Default.ShoppingBag
            "local_cafe" -> Icons.Default.LocalCafe
            "beach_access" -> Icons.Default.BeachAccess
            "checkroom" -> Icons.Default.Checkroom
            "favorite" -> Icons.Default.Favorite
            "payments" -> Icons.Default.Payments
            "account_balance" -> Icons.Default.AccountBalance
            "savings" -> Icons.Default.Savings
            "credit_card" -> Icons.Default.CreditCard
            "hotel" -> Icons.Default.Hotel
            "local_activity" -> Icons.Default.LocalActivity
            else -> Icons.Default.Category
        }
    }

    // List of available icons for selection
    val availableIcons = listOf(
        "home", "medical_services", "shopping_cart", "sports_esports",
        "restaurant", "movie", "work", "school", "directions_car",
        "flight", "fitness_center", "pets", "phone", "computer",
        "shopping_bag", "local_cafe", "beach_access", "checkroom",
        "favorite", "payments", "account_balance", "savings", "credit_card",
        "hotel", "local_activity"
    )
}
