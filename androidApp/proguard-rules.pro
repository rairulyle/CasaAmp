# Ktor checks for a JVM debugger through java.lang.management, which Android does not have; that path never runs here.
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
