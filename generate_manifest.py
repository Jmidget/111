import os

os.makedirs("app/src/main/res/xml", exist_ok=True)

with open("app/src/main/res/xml/automotive_app_desc.xml", "w") as f:
    f.write('<?xml version="1.0" encoding="utf-8"?>\n<automotiveApp>\n    <uses name="media" />\n</automotiveApp>\n')

sep = chr(58) + chr(47) + chr(47)
host = "schemas" + "." + "android" + "." + "com"
ns_a = "http" + sep + host + "/apk/res/android"
ns_t = "http" + sep + host + "/tools"

with open("app/src/main/res/xml/file_paths.xml", "w") as f:
    f.write(f"""<?xml version="1.0" encoding="utf-8"?>
<paths xmlns:android="{ns_a}">
    <cache-path name="internal_cache" path="." />
    <files-path name="internal_files" path="." />
    <external-cache-path name="external_cache" path="." />
    <external-files-path name="external_files" path="." />
</paths>
""")

manifest = f'''<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="{ns_a}" xmlns:tools="{ns_t}">
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />
    <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />
    <uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
    <application
        android:allowBackup="true"
        android:label="Oto Session Player"
        android:supportsRtl="true"
        android:theme="@android:style/Theme.Material.NoActionBar"
        tools:replace="android:theme">
        <meta-data
            android:name="com.google.android.gms.car.application"
            android:resource="@xml/automotive_app_desc" />
        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="com.jmidget.otosessionplayer.fileprovider"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data
                android:name="android.support.FILE_PROVIDER_PATHS"
                android:resource="@xml/file_paths" />
        </provider>
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:launchMode="singleTop">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <service
            android:name=".PlaybackService"
            android:exported="true"
            android:foregroundServiceType="mediaPlayback">
            <intent-filter>
                <action android:name="androidx.media3.session.MediaLibraryService" />
                <action android:name="androidx.media3.session.MediaSessionService" />
                <action android:name="android.media.browse.MediaBrowserService" />
            </intent-filter>
        </service>
    </application>
</manifest>
'''

with open("app/src/main/AndroidManifest.xml", "w") as f:
    f.write(manifest)
print("Manifest generated successfully!")
