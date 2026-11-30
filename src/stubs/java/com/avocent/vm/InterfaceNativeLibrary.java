package com.avocent.vm;

/**
 * Compile-time declaration of the drive interface in HP's avctVM.jar, which
 * provides the real one at run time. Never packaged.
 */
public interface InterfaceNativeLibrary {
    void initLib() throws com.avocent.lib.b.a;

    int findDrives(String[] names, String[] descriptions) throws com.avocent.lib.b.a;

    boolean storageCheckVerify(String path) throws com.avocent.lib.b.a;

    boolean hasAccessRights(String path) throws com.avocent.lib.b.a;

    int getCdCapacity(String path, int[] capacity) throws com.avocent.lib.b.a;

    int getCdToc(String path, byte[] toc) throws com.avocent.lib.b.a;

    int getFloppyCapacity(String path, int[] capacity) throws com.avocent.lib.b.a;

    int lockCd(String path) throws com.avocent.lib.b.a;

    int unlockCd(String path) throws com.avocent.lib.b.a;

    int ejectCd(String path) throws com.avocent.lib.b.a;

    int openDrive(String path, boolean write, boolean exclusive) throws com.avocent.lib.b.a;

    void closeDrive(int handle, boolean unused) throws com.avocent.lib.b.a;

    void seekDrive(int handle, long offset) throws com.avocent.lib.b.a;

    int readDrive(int handle, int length, byte[] buffer) throws com.avocent.lib.b.a;

    int readDrive(int handle, byte[] buffer) throws com.avocent.lib.b.a;

    int readDrive(int handle, int block, int blockSize, byte[] buffer) throws com.avocent.lib.b.a;

    int readCDDevice(int handle, int block, byte[] buffer) throws com.avocent.lib.b.a;

    int writeDrive(int handle, byte[] buffer) throws com.avocent.lib.b.a;

    int writeSectors(int handle, int block, int count, int blockSize, byte[] buffer) throws com.avocent.lib.b.a;

    boolean isFloppyWritable(int handle);

    boolean isDeviceWritable(int handle);
}
