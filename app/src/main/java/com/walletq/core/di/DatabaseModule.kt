package com.walletq.core.di

import android.content.Context
import androidx.room.Room
import com.walletq.core.database.DatabaseCallback
import com.walletq.core.database.WalletQDatabase
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.BudgetDao
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.ExchangeRateDao
import com.walletq.core.database.dao.LedgerDao
import com.walletq.core.database.dao.PlannedPaymentDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.dao.SavingsGoalDao
import com.walletq.core.database.dao.TagDao
import com.walletq.core.database.dao.TransactionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideWalletQDatabase(
        @ApplicationContext context: Context
    ): WalletQDatabase {
        return Room.databaseBuilder(
            context,
            WalletQDatabase::class.java,
            WalletQDatabase.DATABASE_NAME
        )
            .addCallback(DatabaseCallback())
            .addMigrations(
                WalletQDatabase.MIGRATION_1_2,
                WalletQDatabase.MIGRATION_2_3,
                WalletQDatabase.MIGRATION_3_4,
                WalletQDatabase.MIGRATION_4_5,
                WalletQDatabase.MIGRATION_5_6,
                WalletQDatabase.MIGRATION_6_7,
                WalletQDatabase.MIGRATION_7_8,
                WalletQDatabase.MIGRATION_8_9,
                WalletQDatabase.MIGRATION_9_10,
                WalletQDatabase.MIGRATION_10_11
            )
            .build()
    }

    @Provides
    fun provideProfileDao(database: WalletQDatabase): ProfileDao = database.profileDao()

    @Provides
    fun provideAccountDao(database: WalletQDatabase): AccountDao = database.accountDao()

    @Provides
    fun provideCurrencyDao(database: WalletQDatabase): CurrencyDao = database.currencyDao()

    @Provides
    fun provideExchangeRateDao(database: WalletQDatabase): ExchangeRateDao = database.exchangeRateDao()

    @Provides
    fun provideCategoryDao(database: WalletQDatabase): CategoryDao = database.categoryDao()

    @Provides
    fun provideTransactionDao(database: WalletQDatabase): TransactionDao = database.transactionDao()

    @Provides
    fun provideLedgerDao(database: WalletQDatabase): LedgerDao = database.ledgerDao()

    @Provides
    fun provideBudgetDao(database: WalletQDatabase): BudgetDao = database.budgetDao()

    @Provides
    fun provideProfileCleanupDao(database: WalletQDatabase): com.walletq.core.database.dao.ProfileCleanupDao =
        database.profileCleanupDao()

    @Provides
    fun provideProfileBackupDao(database: WalletQDatabase): com.walletq.core.database.dao.ProfileBackupDao =
        database.profileBackupDao()

    @Provides
    fun provideTagDao(database: WalletQDatabase): TagDao = database.tagDao()

    @Provides
    fun providePlannedPaymentDao(database: WalletQDatabase): PlannedPaymentDao = database.plannedPaymentDao()

    @Provides
    fun provideSavingsGoalDao(database: WalletQDatabase): SavingsGoalDao = database.savingsGoalDao()

    @Provides
    @Singleton
    fun provideTransactionRunner(
        database: WalletQDatabase,
        coordinator: com.walletq.core.backup.BackupRestoreCoordinator
    ): com.walletq.core.database.TransactionRunner =
        com.walletq.core.database.RoomTransactionRunner(database, coordinator)
}
