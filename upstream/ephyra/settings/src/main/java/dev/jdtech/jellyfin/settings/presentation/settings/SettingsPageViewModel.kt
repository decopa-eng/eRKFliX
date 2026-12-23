package dev.jdtech.jellyfin.settings.presentation.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.jdtech.jellyfin.settings.domain.AppPreferences
import dev.jdtech.jellyfin.settings.presentation.enums.AppVariant
import dev.jdtech.jellyfin.settings.presentation.enums.DeviceType
import dev.jdtech.jellyfin.settings.presentation.models.PreferenceCategory
import dev.jdtech.jellyfin.settings.presentation.models.PreferenceGroup
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * The view model of one settings page (#969). A subclass lists the rows of its page in [groups];
 * this class holds the state and the events, and [SettingsTree] filters the rows, fills in their
 * values and saves a change.
 */
abstract class SettingsPageViewModel(protected val tree: SettingsTree) : ViewModel() {
    private val _state = MutableStateFlow(SettingsState())
    val state = _state.asStateFlow()

    private val eventsChannel = Channel<SettingsEvent>()
    val events = eventsChannel.receiveAsFlow()

    protected val appPreferences: AppPreferences
        get() = tree.appPreferences

    protected val appVariant: AppVariant
        get() = tree.appVariant

    /** The rows of this page, before [SettingsTree.present] filters them. */
    protected abstract val groups: List<PreferenceGroup>

    /** The options of a dynamic select on this page, worked out again on every load. */
    protected open suspend fun dynamicOptions(): List<Pair<String?, String>> = emptyList()

    fun loadPreferences() {
        viewModelScope.launch {
            val preferenceGroups = tree.present(groups, dynamicOptions())
            _state.emit(_state.value.copy(preferenceGroups = preferenceGroups))
        }
    }

    open fun onAction(action: SettingsAction) {
        when (action) {
            is SettingsAction.OnUpdate -> tree.save(action.preference)
            else -> Unit
        }
    }

    protected fun send(event: SettingsEvent) {
        viewModelScope.launch { eventsChannel.send(event) }
    }

    /** The row that opens [page], a page below this one. */
    protected fun pageCategory(
        page: SettingsPage,
        @StringRes descriptionStringRes: Int? = null,
        @DrawableRes iconDrawableId: Int? = null,
        supportedDeviceTypes: List<DeviceType> = listOf(DeviceType.PHONE, DeviceType.TV),
    ) =
        PreferenceCategory(
            nameStringResource = page.nameStringResource,
            descriptionStringRes = descriptionStringRes,
            iconDrawableId = iconDrawableId,
            supportedDeviceTypes = supportedDeviceTypes,
            onClick = { send(SettingsEvent.NavigateToSettings(page.path)) },
        )

    /** A row that opens a screen of its own, outside these pages. */
    protected fun screenCategory(
        @StringRes nameStringResource: Int,
        event: SettingsEvent,
        @StringRes descriptionStringRes: Int? = null,
        @DrawableRes iconDrawableId: Int? = null,
    ) =
        PreferenceCategory(
            nameStringResource = nameStringResource,
            descriptionStringRes = descriptionStringRes,
            iconDrawableId = iconDrawableId,
            onClick = { send(event) },
        )
}
