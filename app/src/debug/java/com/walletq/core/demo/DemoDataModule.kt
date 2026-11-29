package com.walletq.core.demo

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DemoDataModule {

    @Binds
    @Singleton
    abstract fun bindDemoDataManager(
        impl: DebugDemoDataManager
    ): DemoDataManager
}
