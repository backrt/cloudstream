package com.lagradost.cloudstream3.gentv

import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.util.Log
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.isMovieType
import com.lagradost.cloudstream3.ui.home.HomeViewModel
import com.lagradost.cloudstream3.ui.account.AccountSelectActivity2
import com.lagradost.cloudstream3.utils.AppContextUtils.getNameFull
import com.lagradost.cloudstream3.utils.DataStoreHelper
import kotlinx.coroutines.runBlocking

/** GHCP 1 Continue Watching provider with an optional nine-card media grid. */
class GentvHomeContentService : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private lateinit var incoming: Messenger
    private var callback: Messenger? = null
    private var requestToken: Int = 0

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("gentv-home-content").apply { start() }
        handler = Handler(thread.looper, ::handleMessage)
        incoming = Messenger(handler)
    }

    override fun onBind(intent: Intent?): IBinder? {
        if (intent?.action != BIND_ACTION) {
            Log.w(TAG, "Rejected bind with unexpected action")
            return null
        }
        Log.i(TAG, "Bound by GHCP host")
        return incoming.binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        callback = null
        requestToken = 0
        return false
    }

    private fun handleMessage(request: Message): Boolean {
        if (request.what != MESSAGE_REQUEST || request.replyTo == null) return true
        val callerPackage = GentvHomeContentSecurity.resolveTrustedHostPackage(this, request.sendingUid)
            ?: return true
        val requestData = request.data
        if (requestData.getInt("protocolMajor", -1) != PROTOCOL_MAJOR) return true

        callback = request.replyTo
        requestToken = request.arg1
        try {
            val account = DataStoreHelper.currentAccount
            val recent = runBlocking { HomeViewModel.getResumeWatching() }.orEmpty()
                .take(GentvHomeContentSnapshot.MAX_GRID_ITEMS)
            val covers = recent.mapNotNull { card ->
                val id = card.id ?: return@mapNotNull null
                val poster = card.posterUrl?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                GentvCoverSource(id, poster, card.posterHeaders)
            }
            val coversById = covers.associateBy { it.episodeId }
            val items = recent.mapNotNull { card ->
                val id = card.id ?: return@mapNotNull null
                val actionId = GentvHomeContentSecurity.actionId(this, account, id)
                    ?: return@mapNotNull null
                val cover = coversById[id]
                val progress = card.watchPos?.let { position ->
                    if (position.duration > 0L) {
                        (position.position.toDouble() / position.duration.toDouble()).coerceIn(0.0, 1.0)
                    } else null
                }
                GentvResumeItem(
                    episodeId = id,
                    title = card.name,
                    subtitle = if (card.type?.isMovieType() == false) {
                        getNameFull(null, card.episode, card.season)
                    } else {
                        card.apiName
                    },
                    progress = progress,
                    actionId = actionId,
                    imageUri = cover?.takeIf { GentvCoverCache.isReady(this, it) }
                        ?.let { GentvCoverCache.contentUri(this, it) },
                )
            }

            val mediaGrid = requestData.getBoolean("mediaGrid", false)
            val snapshot = GentvHomeContentSnapshot.build(
                items = items,
                actionActivity = ComponentName(this, AccountSelectActivity2::class.java)
                    .flattenToString(),
                title = getString(R.string.continue_watching),
                emptyTitle = getString(R.string.gentv_nothing_to_continue),
                emptySubtitle = getString(R.string.gentv_watch_something_first),
                moreGroup = getString(R.string.gentv_more_titles),
                earlierGroup = getString(R.string.gentv_earlier_titles),
                mediaGrid = mediaGrid,
            )

            if (GentvHomeContentSecurity.resolveTrustedHostPackage(this, request.sendingUid) != callerPackage ||
                account != DataStoreHelper.currentAccount
            ) {
                invalidate()
                return true
            }
            val response = Message.obtain(null, MESSAGE_SNAPSHOT).apply {
                arg1 = request.arg1
                data = Bundle().apply { putString("snapshot", snapshot) }
            }
            request.replyTo.send(response)
            Log.i(
                TAG,
                "Snapshot sent token=${request.arg1} items=${items.size} " +
                    "chars=${snapshot.length} mediaGrid=$mediaGrid",
            )
            prepareCovers(covers)
        } catch (error: Exception) {
            Log.w(TAG, "Snapshot failed: ${error.javaClass.simpleName}")
        }
        return true
    }

    private fun prepareCovers(covers: List<GentvCoverSource>) {
        if (covers.all { GentvCoverCache.isReady(this, it) }) return
        GentvCoverCache.prefetch(this, covers) {
            if (::handler.isInitialized) {
                // GenTV parses and validates snapshots off the main thread. A memory-cache hit can
                // finish before the first snapshot has been presented; invalidating immediately then
                // clears that snapshot before the host can refocus the tile. Let the first response
                // settle, and stay outside the host's one-second invalidation throttle.
                handler.postDelayed({
                    Log.i(TAG, "Covers prepared; refreshing GHCP snapshot")
                    invalidate()
                }, COVER_INVALIDATION_DELAY_MS)
            }
        }
    }

    private fun invalidate() {
        val activeCallback = callback ?: return
        val token = requestToken
        callback = null
        requestToken = 0
        try {
            activeCallback.send(Message.obtain(null, MESSAGE_INVALIDATE).apply { arg1 = token })
            Log.i(TAG, "Snapshot invalidated token=$token")
        } catch (_: Exception) {
            // The host session has already ended.
        }
    }

    override fun onDestroy() {
        invalidate()
        thread.quitSafely()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "GentvHomeContent"
        private const val BIND_ACTION = "com.gentv.tv.home.BIND_CONTENT"
        private const val MESSAGE_REQUEST = 1
        private const val MESSAGE_SNAPSHOT = 2
        private const val MESSAGE_INVALIDATE = 3
        private const val PROTOCOL_MAJOR = 1
        private const val COVER_INVALIDATION_DELAY_MS = 1_200L
    }
}
