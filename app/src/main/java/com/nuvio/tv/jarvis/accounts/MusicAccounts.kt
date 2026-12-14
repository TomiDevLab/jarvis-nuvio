package com.nuvio.tv.jarvis.accounts

import android.app.Application
import android.content.Context
import android.content.Intent
import com.opentune.OpenTuneApp
import com.opentune.data.KeystoreSealer
import com.opentune.data.account.AccountStore
import com.opentune.data.model.Account
import com.opentune.ui.account.SignInActivity
import com.opentune.ui.spotify.SpotifyConnectActivity
import com.opentune.ui.spotify.SpotifyConnection
import kotlinx.coroutines.flow.StateFlow

/**
 * Settings → Účty bridge to the real Music (OpenTune) sign-ins, so the page
 * shows and controls the same connection Music uses instead of a second,
 * unused token copy:
 *
 * - YouTube Music: Google's own sign-in page in [SignInActivity]; the
 *   password only ever goes to Google. The session cookie is sealed with an
 *   AndroidKeyStore key by [AccountStore], device-only, never synced.
 * - Spotify: Spotify's own sign-in page in [SpotifyConnectActivity]; its
 *   session cookie stays in the app's WebView cookie store on the device
 *   (not Keystore-sealed — that is the honest limit of the WebView store),
 *   never synced. Disconnecting clears the cookies and drops the playlists
 *   Spotify brought into the Music library.
 * - YouTube: the YouTube module is account-free; it shares the Google
 *   account above, so its row mirrors that sign-in and says so.
 *
 * No OAuth client is bundled or registered in the user's name: official
 * YouTube/Spotify OAuth would need a registered app/project with its own
 * client ID, which this app does not ship.
 */
object MusicAccounts {

    /** Service ids whose rows are backed by the Music sign-ins above. */
    val serviceIds = setOf("spotify", "youtube_music", "youtube")

    val youtubeMusicSignedIn: StateFlow<Boolean> = AccountStore.signedIn
    val youtubeMusicAccount: StateFlow<Account?> = AccountStore.account
    val spotifyConnected: StateFlow<Boolean> = SpotifyConnection.connected
    val spotifyProblem: StateFlow<String?> = SpotifyConnection.problem

    private var accountStoreReady = false

    /**
     * Makes the stored sign-in state readable without booting all of Music:
     * loads the sealed YouTube Music accounts (skipped when Music already
     * did, which a non-empty account list or a live sign-in shows) and
     * re-reads the Spotify cookie. Safe to call on every page open/resume.
     */
    @Synchronized
    fun ensureState(context: Context) {
        if (!accountStoreReady) {
            if (!AccountStore.signedIn.value && AccountStore.accounts.value.isEmpty()) {
                runCatching {
                    AccountStore.init(
                        context.applicationContext,
                        KeystoreSealer("opentune.account.session")
                    )
                }
            }
            accountStoreReady = true
        }
        SpotifyConnection.refresh()
    }

    /** Google sign-in for YouTube Music (and the shared YouTube account). */
    fun youtubeMusicSignInIntent(context: Context): Intent =
        SignInActivity.intent(context)

    /** Spotify's own sign-in page. */
    fun spotifyConnectIntent(context: Context): Intent =
        Intent(context, SpotifyConnectActivity::class.java)

    /**
     * Signs the active Google account out and deletes its sealed session
     * from the device. If another account is saved in Music it becomes
     * active (the page then still shows connected, with that account).
     */
    fun disconnectYouTubeMusic() {
        AccountStore.signOut()
    }

    /**
     * Disconnects Spotify: clears its cookies and drops its playlists from
     * the Music library. Full Music init first (idempotent, the same call
     * opening Music makes) so the library drop is persisted even when Music
     * was never opened in this process.
     */
    fun disconnectSpotify(context: Context) {
        runCatching { OpenTuneApp.init(context.applicationContext as Application) }
        SpotifyConnection.disconnect()
    }
}
