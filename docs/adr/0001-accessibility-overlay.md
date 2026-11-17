# Draw the island with an accessibility overlay

The island must sit over the status bar, around the camera. A normal overlay (SYSTEM_ALERT_WINDOW) is drawn under the status bar, so Free Island draws with TYPE_ACCESSIBILITY_OVERLAY from an AccessibilityService. The cost is Play's Accessibility API declaration, a prominent disclosure before setup, and the service being declared `isAccessibilityTool="false"`.
