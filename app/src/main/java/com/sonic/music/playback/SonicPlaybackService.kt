package com.sonic.music.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.sonic.music.MainActivity
import com.sonic.music.data.PreferencesRepository

class SonicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    private inner class SonicSessionCallback : MediaSession.Callback {
        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val connectionResult = super.onConnect(session, controller)
            val sessionCommands = connectionResult.availableSessionCommands
                .buildUpon()
                .add(COMMAND_PLAY_NEXT)
                .add(COMMAND_SET_SHUFFLE_ORDER)
                .build()
            return MediaSession.ConnectionResult.accept(
                sessionCommands,
                connectionResult.availablePlayerCommands
            )
        }

        @OptIn(UnstableApi::class)
        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ACTION_PLAY_NEXT) {
                val mediaItem = MediaItemMapper.fromPlayNextBundle(args)
                val pendingCount = args.getInt(MediaItemMapper.ARG_PENDING_PLAY_NEXT_COUNT, 0)
                return if (mediaItem != null) {
                    PlayNextQueueHelper.insertForPlayNext(
                        player = session.player,
                        mediaItem = mediaItem,
                        pendingPlayNextCount = pendingCount
                    )
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                } else {
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                }
            }
            if (customCommand.customAction == ACTION_SET_SHUFFLE_ORDER) {
                val player = session.player as? ExoPlayer
                    ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                val order = args.getIntArray(ShuffleCycleHelper.ARG_SHUFFLE_ORDER)
                if (order == null || !ShuffleCycleHelper.isValidOrder(order, player.mediaItemCount)) {
                    return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                }
                val seed = args.getLong(ShuffleCycleHelper.ARG_SHUFFLE_SEED, System.nanoTime())
                player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, seed))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val prefs = PreferencesRepository(this)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                shuffleModeEnabled = prefs.isShuffleEnabled()
                repeatMode = prefs.getRepeatMode().playerRepeatMode
            }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(SonicSessionCallback())
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null ||
            !player.playWhenReady ||
            player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_PLAY_NEXT = "com.sonic.music.action.PLAY_NEXT"
        val COMMAND_PLAY_NEXT = SessionCommand(ACTION_PLAY_NEXT, Bundle.EMPTY)
        const val ACTION_SET_SHUFFLE_ORDER = "com.sonic.music.action.SET_SHUFFLE_ORDER"
        val COMMAND_SET_SHUFFLE_ORDER = SessionCommand(ACTION_SET_SHUFFLE_ORDER, Bundle.EMPTY)
    }
}
