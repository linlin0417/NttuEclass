package tw.edu.irika.nttueclass.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import tw.edu.irika.nttueclass.data.local.security.SecureCredentialStorage
import tw.edu.irika.nttueclass.data.remote.billing.BillingManager
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object BillingModule {

    @Provides
    @Singleton
    fun provideBillingManager(
        @ApplicationContext context: Context,
        storage: SecureCredentialStorage,
        dispatchers: DispatcherProvider
    ): BillingManager {
        return BillingManager(
            context = context,
            storage = storage,
            dispatchers = dispatchers
        )
    }
}
