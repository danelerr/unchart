# Glance uses the concrete class name to associate each widget with its receivers.
# Keep the two identities distinct when R8 merges sibling classes in release builds.
-keep class com.unchart.widget.TokenWidget
-keep class com.unchart.widget.WhyWidget
