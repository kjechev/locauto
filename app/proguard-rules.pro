# Room, Hilt, WorkManager and kotlinx.serialization ship their own consumer rules.
# Backup DTOs: keep serializers so old and new backups always stay readable.
-keepclassmembers class com.kzhechev.locauto.data.backup.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
# Enum names are stored in the database and in backups.
-keepclassmembers enum com.kzhechev.locauto.core.model.** { *; }
-keepattributes SourceFile,LineNumberTable
