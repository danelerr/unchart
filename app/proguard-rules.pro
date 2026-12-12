# Glance uses the concrete class name to associate each widget with its receivers.
# Keep the two identities distinct when R8 merges sibling classes in release builds.
-keep class com.unchart.widget.WindowWidget
-keep class com.unchart.widget.SealWidget
