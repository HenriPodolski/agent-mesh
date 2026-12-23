package com.webjected.agentmesh.ui.model

sealed interface BackNavigationAction {
    data object CloseDrawer : BackNavigationAction
    data class NavigateTo(val destination: AppDestination) : BackNavigationAction
    data object ExitApp : BackNavigationAction
}

object AppBackNavigationPolicy {
    fun resolve(
        isDrawerOpen: Boolean,
        destination: AppDestination,
        activeThreadId: String,
    ): BackNavigationAction = when {
        isDrawerOpen -> BackNavigationAction.CloseDrawer
        destination == AppDestination.PLANNED_TASKS ||
            destination == AppDestination.SETTINGS ||
            destination == AppDestination.ABOUT -> {
            val target = if (activeThreadId.isNotBlank()) {
                AppDestination.ACTIVE_CHAT
            } else {
                AppDestination.EMPTY_CHAT
            }
            BackNavigationAction.NavigateTo(target)
        }
        else -> BackNavigationAction.ExitApp
    }
}
