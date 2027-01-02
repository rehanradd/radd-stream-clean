package com.raddstream.app.di

import com.raddstream.app.data.ServerSettingsRepository
import com.raddstream.app.player.AdInventory
import com.raddstream.app.player.AdProvider
import com.raddstream.app.player.NoAdProvider
import com.raddstream.app.player.RoutingAdProvider
import com.raddstream.app.player.AdSwitch
import com.raddstream.app.player.AdWallClock
import com.raddstream.app.player.DataStoreAdSwitch
import com.raddstream.app.player.DataStoreDownloadAdPolicy
import com.raddstream.app.player.DownloadAdPolicy
import com.raddstream.app.player.ProviderAdInventory
import com.raddstream.app.player.NoRewardedAdProvider
import com.raddstream.app.player.RewardedAdProvider
import com.raddstream.app.player.SystemAdWallClock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * The two bindings an ad integration is allowed to change.
 *
 * Both are deliberately singletons and both are deliberately the *boring* implementation: the
 * cadence reads the wall clock because its stamps have to survive a reboot, and the inventory says
 * nothing can be filled because this build ships no ad SDK. Replacing the second one is what
 * turning an SDK on means — the caps in [AdCadenceLimits] stay exactly where they are, which is
 * the point of wiring the question through an interface instead of asking the network at a call
 * site.
 */
@Module
@InstallIn(SingletonComponent::class)
object AdModule {

    @Provides
    @Singleton
    fun provideAdWallClock(): AdWallClock = SystemAdWallClock()

    /**
     * Governor inventory reads the provider binding, so swapping that
     * one binding arms every surface under the same caps. Today the
     * provider is [NoAdProvider]: nothing can be filled, every ask
     * ends as `None`, and no viewer ever waits on a placeholder.
     */
    @Provides
    @Singleton
    fun provideAdInventory(provider: AdProvider): AdInventory =
        ProviderAdInventory(provider)

    /**
     * Provider-agnostic binding: routes by panel provider name
     * (house/monetag/inmobi/adsterra stubs, all fail-closed today —
     * no SDK dependency, no hardcoded IDs; house creative renders
     * as cards, interim direct/smartlink URLs ride house config).
     * A future SDK swaps one stub body. No Google AdSense/AdMob.
     */
    @Provides
    @Singleton
    fun provideAdProvider(): AdProvider = RoutingAdProvider()

    /**
     * The rewarded surface's binding, on the same rule as the inventory above: until a
     * rewarded SDK is wired, the answer is "no network". The VIP screen hides the offer
     * entirely while this binding stands, so no tap can grant a pass without an ad — and
     * wiring a real network swaps this one line, not the screen or the grant path.
     */
    @Provides
    @Singleton
    fun provideRewardedAdProvider(): RewardedAdProvider = NoRewardedAdProvider()

    /**
     * The operator's switch, read from the DataStore mirror that
     * [com.raddstream.app.data.RemoteConfigWatcher] keeps in step with `/api/v1/app/remote-config`.
     * Bound through [AdSwitch] so the governor's every-ask read is the same fail-closed rule a JVM
     * test can drive with a boolean, rather than a DataStore dependency inside the class that
     * decides whether a viewer sees an ad.
     */
    @Provides
    @Singleton
    fun provideAdSwitch(settings: ServerSettingsRepository): AdSwitch = DataStoreAdSwitch(settings)

    /** Panel placement + VIP facts for the download triggers; fail-closed. */
    @Provides
    @Singleton
    fun provideDownloadAdPolicy(settings: ServerSettingsRepository): DownloadAdPolicy =
        DataStoreDownloadAdPolicy(settings)
}
