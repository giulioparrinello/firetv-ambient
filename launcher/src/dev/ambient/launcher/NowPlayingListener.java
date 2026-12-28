package dev.ambient.launcher;

import android.service.notification.NotificationListenerService;

/**
 * Empty on purpose: Android hands out the list of active media sessions (title and artist from
 * Spotify, SmartTube, ...) only to apps with an enabled notification listener.
 * install.ps1 enables it with "cmd notification allow_listener".
 */
public class NowPlayingListener extends NotificationListenerService {
}
