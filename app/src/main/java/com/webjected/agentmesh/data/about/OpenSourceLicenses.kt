package com.webjected.agentmesh.data.about

import androidx.compose.runtime.Immutable

@Immutable
data class OpenSourceLicenseEntry(
    val id: String,
    val name: String,
    val author: String,
    val version: String,
    val licenseName: String,
    val url: String,
    val licenseText: String,
)

object OpenSourceLicenseCatalog {

    private const val APACHE_2_TEXT = """Apache License, Version 2.0 (January 2004)
http://www.apache.org/licenses/

Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the License. You may obtain a copy of the License at:
http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language governing permissions and limitations under the License."""

    private const val BSD_2_TEXT = """BSD 2-Clause License

Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED."""

    private const val SIL_OFL_1_1_TEXT = """SIL Open Font License, Version 1.1 (26 February 2007)

Permission is hereby granted, free of charge, to any person obtaining a copy of the Font Software, to use, study, copy, merge, embed, modify, redistribute, and sell modified and unmodified copies of the Font Software, subject to the following conditions:
1) Neither the Font Software nor any of its individual components may be sold by itself.
2) Original or Modified Versions of the Font Software may be bundled, redistributed and/or sold with any software, provided that each copy contains the above copyright notice and this license.
3) The Font Software is provided "AS IS", without warranty of any kind."""

    private const val ANDROID_SDK_LICENSE_TEXT = """Android Software Development Kit License Agreement (Proprietary)
https://developer.android.com/studio/terms.html

Google Play Billing Library (com.android.billingclient:billing and billing-ktx) is proprietary software provided by Google LLC under the Android Software Development Kit License Agreement, not under an open-source license.

Agent Mesh grants an explicit additional permission under Section 7 of the GNU General Public License v3 to link and distribute Agent Mesh with the Google Play Billing Library for Google Play builds (see NOTICE)."""

    const val APP_LICENSE_SPDX = "GPL-3.0-or-later"
    const val APP_LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"

    const val APP_LICENSE_NOTICE_TEXT = """Agent Mesh — Copyright (C) 2026 Henri Podolski

This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version (SPDX: GPL-3.0-or-later).

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.

Irrevocability of Published Releases:
Pursuant to Sections 2 and 10 of the GNU GPL v3, any version of Agent Mesh released under the GPL-3.0-or-later remains permanently licensed under the GPL for all recipients.

Trademark & Brand Exclusion (GPL v3 Section 7(e)):
The name "Agent Mesh", the Agent Mesh tetrahedron logo/app icon, and Webjected brand identifiers are expressly excluded from the GPL license grant. Modified distributions must use a distinct name, icon, and application ID.

Additional Permission for Google Play Billing (GPL v3 Section 7):
Permission is granted to link and distribute Agent Mesh with Google's proprietary Google Play Billing Library (Android Software Development Kit License Agreement) for Google Play builds. Downstream forks that remove Play Billing may remove this permission."""

    val entries: List<OpenSourceLicenseEntry> = listOf(
        OpenSourceLicenseEntry(
            id = "androidx_compose",
            name = "AndroidX Jetpack Compose & Material 3",
            author = "The Android Open Source Project (Google)",
            version = "BOM 2026.03.01",
            licenseName = "Apache-2.0",
            url = "https://developer.android.com/jetpack/compose",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "androidx_core_lifecycle",
            name = "AndroidX Core, Activity, Lifecycle & DocumentFile",
            author = "The Android Open Source Project (Google)",
            version = "Core 1.18.0 · Lifecycle 2.11.1",
            licenseName = "Apache-2.0",
            url = "https://developer.android.com/jetpack/androidx",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "androidx_room",
            name = "AndroidX Room Persistence Library",
            author = "The Android Open Source Project (Google)",
            version = "2.8.5",
            licenseName = "Apache-2.0",
            url = "https://developer.android.com/training/data-storage/room",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "androidx_datastore",
            name = "AndroidX DataStore Preferences",
            author = "The Android Open Source Project (Google)",
            version = "1.3.0",
            licenseName = "Apache-2.0",
            url = "https://developer.android.com/topic/libraries/architecture/datastore",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "androidx_work",
            name = "AndroidX WorkManager",
            author = "The Android Open Source Project (Google)",
            version = "2.12.0",
            licenseName = "Apache-2.0",
            url = "https://developer.android.com/topic/libraries/architecture/workmanager",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "dagger_hilt",
            name = "Dagger Hilt & AndroidX Hilt",
            author = "Google LLC",
            version = "2.61 / 1.4.0",
            licenseName = "Apache-2.0",
            url = "https://dagger.dev/hilt/",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "google_tink",
            name = "Google Tink for Android",
            author = "Google LLC",
            version = "1.24.0",
            licenseName = "Apache-2.0",
            url = "https://developers.google.com/tink",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "litert_lm",
            name = "Google AI Edge LiteRT-LM",
            author = "Google LLC",
            version = "0.20.1",
            licenseName = "Apache-2.0",
            url = "https://ai.google.dev/edge",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "play_billing",
            name = "Google Play Billing Library (KTX)",
            author = "Google LLC",
            version = "9.2.1",
            licenseName = "Proprietary (Android SDK License)",
            url = "https://developer.android.com/studio/terms.html",
            licenseText = ANDROID_SDK_LICENSE_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "okhttp",
            name = "OkHttp & OkHttp SSE",
            author = "Square, Inc.",
            version = "5.5.1",
            licenseName = "Apache-2.0",
            url = "https://square.github.io/okhttp/",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "kotlinx_serialization",
            name = "Kotlinx Serialization & Coroutines",
            author = "JetBrains s.r.o.",
            version = "1.13.0 / 1.11.0",
            licenseName = "Apache-2.0",
            url = "https://github.com/Kotlin/kotlinx.serialization",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "commonmark",
            name = "commonmark-java (GFM Tables & Strikethrough)",
            author = "Atlassian / commonmark-java contributors",
            version = "0.33.0",
            licenseName = "BSD-2-Clause",
            url = "https://github.com/commonmark/commonmark-java",
            licenseText = BSD_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "coil",
            name = "Coil 3 (Compose Image Loading)",
            author = "Coil Contributors",
            version = "3.3.0",
            licenseName = "Apache-2.0",
            url = "https://coil-kt.github.io/coil/",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "pdfbox_android",
            name = "PDFBox-Android",
            author = "Tom Roush / Apache PDFBox",
            version = "2.0.27.0",
            licenseName = "Apache-2.0",
            url = "https://github.com/TomRoush/PdfBox-Android",
            licenseText = APACHE_2_TEXT,
        ),
        OpenSourceLicenseEntry(
            id = "jetbrains_mono",
            name = "JetBrains Mono Typeface",
            author = "JetBrains s.r.o.",
            version = "Bundled TTF",
            licenseName = "SIL OFL 1.1",
            url = "https://www.jetbrains.com/lp/mono/",
            licenseText = SIL_OFL_1_1_TEXT,
        ),
    )
}
