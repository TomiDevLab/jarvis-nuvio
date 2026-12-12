package com.opentune

import androidx.core.content.FileProvider

/** Nuvio Jarvis: distinct provider class so it can coexist with the host
 * app's own FileProvider (same class with different authorities fails the
 * manifest merger). Authority stays ${applicationId}.share. */
class ShareFileProvider : FileProvider()
