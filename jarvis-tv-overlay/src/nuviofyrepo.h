// Casa (2026-12-13): the public repository of Nuviofy, in one place: the update check, the
// contact address of the User-Agent, the QR of the empty Home and the files fetched from the
// tag of the running version (missing art, Arabic font).
// Jarvis: this build updates from the Jarvis fork (TomiDevLab/jarvis-nuvio) instead of
// upstream, so the update check, the User-Agent contact and the raw-tag fetches all
// point there. The fork must carry the same tags (v<version>) and the same paths
// (deploy/app/...) for the raw fetches to keep working; until it exists, the update
// check simply finds nothing. Internal names (this file, NV_REPO_*) stay as they are.
#ifndef NV_NUVIOFYREPO_H
#define NV_NUVIOFYREPO_H

#define NV_REPO_SLUG "TomiDevLab/jarvis-nuvio"
#define NV_REPO_URL  "https://github.com/" NV_REPO_SLUG
// Followed by "<version>/<path in the repository>".
#ifdef NV_NUVIOFY
#define NV_REPO_RAW_TAG "https://raw.githubusercontent.com/" NV_REPO_SLUG "/v"
#else
#define NV_REPO_RAW_TAG "https://raw.githubusercontent.com/iqui27/nuvio-native-legacy/v"
#endif

#endif
