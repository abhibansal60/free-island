# Read only the foreground app's name, never window content

The accessibility service subscribes only to typeWindowStateChanged and does not set canRetrieveWindowContent. It knows which app is in front (to hide in apps the user picks, and in a built-in list of banking and password apps when the user turns that on) and nothing on screen. The built-in list matches the same package name; it adds no new access.

Fullscreen apps are detected without window content: `WindowManager.currentWindowMetrics` reports whether the status bar is visible. Nothing announces a change, so the service reads it for 5 s after an app switch and shortly after any touch (the overlay gets `ACTION_OUTSIDE` for every touch), and every second only while an app is fullscreen, because a hidden island gets no touches.

## Considered Options

Reading window content to detect fullscreen (TheNotch does this). Rejected: it widens what Play reviews and what the disclosure must say. The overlay's own insets never report the status bar, so they can't be used either. Polling the window metrics all the time was rejected for its idle CPU cost.
