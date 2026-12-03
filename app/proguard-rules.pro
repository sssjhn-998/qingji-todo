# Keep Glance AppWidget, ActionCallbacks, BroadcastReceivers, Dynamic Island Service, and Room
-keep class com.qingji.todo.widget.** { *; }
-keep class com.qingji.todo.reminder.** { *; }
-keep class com.qingji.todo.data.** { *; }
-keep class com.qingji.todo.island.** { *; }
-keep class com.qingji.todo.lockscreen.** { *; }
-keep class com.qingji.todo.ota.** { *; }
-keep class com.qingji.todo.tile.** { *; }
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
-keep class * extends androidx.glance.appwidget.GlanceAppWidget {
    public <init>();
}
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver {
    public <init>();
}
