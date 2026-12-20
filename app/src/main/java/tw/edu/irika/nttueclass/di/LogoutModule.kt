package tw.edu.irika.nttueclass.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import tw.edu.irika.nttueclass.data.repository.LogoutCoordinator
import tw.edu.irika.nttueclass.domain.auth.ILogoutCoordinator
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LogoutModule {

    @Binds
    @Singleton
    abstract fun bindLogoutCoordinator(impl: LogoutCoordinator): ILogoutCoordinator
}
