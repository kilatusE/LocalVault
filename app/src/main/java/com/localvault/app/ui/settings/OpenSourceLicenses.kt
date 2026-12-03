package com.localvault.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localvault.app.ui.theme.VaultTheme

internal data class OssLicenseEntry(
    val libraryName: String,
    val artifact: String,
    val copyright: String,
    val licenseName: String,
    val licenseText: String
)

internal object OpenSourceLicenses {
    private const val APACHE_2_0_TEXT = """Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License."""

    private const val SQLCIPHER_BSD_TEXT = """Copyright (c) 2008-2024 Zetetic, LLC
All rights reserved.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:
    * Redistributions of source code must retain the above copyright
      notice, this list of conditions and the following disclaimer.
    * Redistributions in binary form must reproduce the above copyright
      notice, this list of conditions and the following disclaimer in the
      documentation and/or other materials provided with the distribution.
    * Neither the name of the ZETETIC LLC nor the
      names of its contributors may be used to endorse or promote products
      derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY ZETETIC LLC ''AS IS'' AND ANY
EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL ZETETIC LLC BE LIABLE FOR ANY
DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
(INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE."""

    private const val BOUNCY_CASTLE_MIT_TEXT = """Copyright (c) 2000-2024 The Legion of the Bouncy Castle Inc. (https://www.bouncycastle.org)

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE."""

    val entries: List<OssLicenseEntry> = listOf(
        OssLicenseEntry(
            libraryName = "Bouncy Castle Crypto APIs",
            artifact = "org.bouncycastle:bcprov-jdk18on (1.79)",
            copyright = "Copyright (c) 2000-2024 The Legion of the Bouncy Castle Inc.",
            licenseName = "MIT License",
            licenseText = BOUNCY_CASTLE_MIT_TEXT
        ),
        OssLicenseEntry(
            libraryName = "SQLCipher for Android",
            artifact = "net.zetetic:sqlcipher-android (4.6.1)",
            copyright = "Copyright (c) 2008-2024 Zetetic, LLC",
            licenseName = "BSD 3-Clause License",
            licenseText = SQLCIPHER_BSD_TEXT
        ),
        OssLicenseEntry(
            libraryName = "OpenSSL (bundled in SQLCipher)",
            artifact = "OpenSSL cryptographic library",
            copyright = "Copyright (c) 1998-2024 The OpenSSL Project",
            licenseName = "Apache License 2.0",
            licenseText = APACHE_2_0_TEXT
        ),
        OssLicenseEntry(
            libraryName = "AndroidX / Jetpack Libraries",
            artifact = "androidx.core, activity, fragment, lifecycle, compose, material3, navigation, biometric, autofill, room, sqlite, profileinstaller, appcompat",
            copyright = "Copyright The Android Open Source Project",
            licenseName = "Apache License 2.0",
            licenseText = APACHE_2_0_TEXT
        ),
        OssLicenseEntry(
            libraryName = "Kotlin & JetBrains Libraries",
            artifact = "kotlin-stdlib, kotlinx-coroutines, kotlinx-serialization-core, jetbrains-annotations",
            copyright = "Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors",
            licenseName = "Apache License 2.0",
            licenseText = APACHE_2_0_TEXT
        ),
        OssLicenseEntry(
            libraryName = "Guava ListenableFuture",
            artifact = "com.google.guava:listenablefuture (1.0)",
            copyright = "Copyright The Guava Authors",
            licenseName = "Apache License 2.0",
            licenseText = APACHE_2_0_TEXT
        )
    )
}

@Composable
internal fun OpenSourceLicensesDialog(onDismiss: () -> Unit) {
    val colors = VaultTheme.colors

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "オープンソースライセンス",
                color = colors.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(OpenSourceLicenses.entries, key = { it.libraryName }) { entry ->
                    OssLicenseItemCard(entry)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("閉じる", color = colors.accent)
            }
        }
    )
}

@Composable
private fun OssLicenseItemCard(entry: OssLicenseEntry) {
    val colors = VaultTheme.colors
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceElevated),
        border = BorderStroke(1.dp, colors.border)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.libraryName,
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${entry.licenseName} • ${entry.copyright}",
                        color = colors.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "折りたたむ" else "ライセンス文を表示",
                    tint = colors.textSecondary
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = entry.artifact,
                        color = colors.accent,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = entry.licenseText,
                        color = colors.textSecondary,
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}
