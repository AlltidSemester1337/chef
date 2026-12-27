package com.formulae.chef

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.formulae.chef.feature.useraccount.AccountDeletionViewModel
import com.formulae.chef.services.authentication.UserSessionService
import com.formulae.chef.services.backend.ChefBackendClient
import com.formulae.chef.services.persistence.FirestoreLocalAccountData

class AccountDeletionViewModelFactory(
    private val userSessionService: UserSessionService,
    private val context: Context
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        val application = context.applicationContext as ChefApplication
        return AccountDeletionViewModel(
            userSessionService = userSessionService,
            deletionService = ChefBackendClient(BuildConfig.chefBackendUrl),
            localAccountData = FirestoreLocalAccountData(application, application.applicationScope)
        ) as T
    }
}
