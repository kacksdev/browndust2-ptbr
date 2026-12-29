package com.kacks.bd2ptbr;
import android.os.ParcelFileDescriptor;

// No arbitrary command, destination root, account path or network API.
interface IGameFileService {
    void destroy() = 16777114;
    int serviceUid() = 1;
    void requireGameClosed() = 2;
    long availableBytes() = 3;
    String[] sourcePaths() = 4;
    String fingerprint(String relativePath) = 5;
    ParcelFileDescriptor openRead(String relativePath) = 6;
    void replace(String relativePath, in ParcelFileDescriptor source, long bytes,
        String sha256, long expectedBytes, String expectedSha256) = 7;
}
