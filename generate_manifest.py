import os

os.makedirs("app/src/main/res/xml", exist_ok=True)
os.makedirs("app/src/main/res/drawable", exist_ok=True)
os.makedirs("app/src/main/res/mipmap-anydpi-v26", exist_ok=True)

sep = chr(58) + chr(47) + chr(47)
host = "schemas" + "." + "android" + "." + "com"
ns_a = "http" + sep + host + "/apk/res/android"
ns_t = "http" + sep + host + "/tools"

with open("app/src/main/res/xml/automotive_app_desc.xml", "w") as f:
    f.write('<?xml version="1.0" encoding="utf-8"?>\n<automotiveApp>\n    <uses name="media" />\n</automotiveApp>\n')

with open("app/src/main/res/xml/file_paths.xml", "w") as f:
    f.write(f'''<?xml version="1.0" encoding="utf-8"?>
<paths xmlns:android="{ns_a}">
    <cache-path name="internal_cache" path="." />
    <files-path name="internal_files" path="." />
    <external-cache-path name="external_cache" path="." />
    <external-files-path name="external_files" path="." />
</paths>
''')

with open("app/src/main/res/drawable/ic_launcher_background.xml", "w") as f:
    f.write(f'''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="{ns_a}"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#1A131D"
        android:pathData="M0,0h108v108h-108z" />
    <path
        android:fillColor="#2D1C33"
        android:pathData="M54,12 A42,42 0 1,1 53.99,12 Z" />
</vector>
''')

with open("app/src/main/res/drawable/ic_launcher_foreground.xml", "w") as f:
    f.write(f'''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="{ns_a}"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#00000000"
        android:strokeColor="#F4B8C4"
        android:strokeWidth="3.2"
        android:pathData="M54,24 A30,30 0 1,1 53.99,24 Z" />
    <path
        android:fillColor="#00000000"
        android:strokeColor="#D094A4"
        android:strokeAlpha="0.55"
        android:strokeWidth="1.4"
        android:pathData="M54,31 A23,23 0 1,1 53.99,31 Z" />
    <path
        android:fillColor="#FFD8E4"
        android:pathData="M46,41 L66,54 L46,67 Z" />
    <path
        android:fillColor="#FFB870"
        android:pathData="M71,46 h2.8 v16 h-2.8 z M76,41 h2.8 v26 h-2.8 z" />
</vector>
''')

with open("app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml", "w") as f:
    f.write(f'''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="{ns_a}">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
''')

with open("app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml", "w") as f:
    f.write(f'''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="{ns_a}">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
''')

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
        android:icon="@mipmap/ic_launcher"
        android:roundIcon="@mipmap/ic_launcher_round"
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
print("Manifest and Vinyl Pulse icons generated successfully!")
