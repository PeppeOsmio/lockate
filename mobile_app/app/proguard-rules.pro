# Navigation finds the enum arguments of a route by their class name
-keep enum com.peppeosmio.lockate.ui.routes.** { *; }

# Unknown errors show their class name to the user, and the send log writes it too
-keepnames class * extends java.lang.Throwable
