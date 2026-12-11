package com.ronanplugins.bettersync.editor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.Arrays;
import java.util.EnumSet;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;

/** Save-only third-party target writes. No reload and no source-baseline comparison. */
public final class TargetConfigFiles {
    private TargetConfigFiles() { }
    private static long highest(Path directory) throws IOException {
        long max = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "config-*.yml")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (name.matches("config-[0-9]+\\.yml")) {
                    try { max = Math.max(max, Long.parseLong(name.substring(7, name.length()-4))); }
                    catch (NumberFormatException e) { throw new IOException("Backup number exceeds supported range"); }
                }
            }
        }
        return max;
    }
    private static void backup(Path file, byte[] bytes, Path original) throws IOException {
        FileAttribute<?>[] attributes = Files.getFileStore(file.getParent()).supportsFileAttributeView("posix")
            ? new FileAttribute<?>[]{PosixFilePermissions.asFileAttribute(Files.getPosixFilePermissions(original))}
            : new FileAttribute<?>[0];
        try (FileChannel channel = FileChannel.open(file, EnumSet.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), attributes)) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) channel.write(buffer);
            channel.force(true);
        }
        if (!Arrays.equals(bytes, Files.readAllBytes(file))) throw new IOException("Backup verification failed");
    }
    public static synchronized Path[] save(Path target, Path companionBackups, byte[] edited) throws IOException {
        if (edited.length > EditorFiles.MAX_BYTES) throw new IOException("Configuration exceeds 128 KiB");
        Files.createDirectories(companionBackups);
        Path targetFolder = target.getParent();
        long number = Math.max(highest(targetFolder), highest(companionBackups));
        byte[] snapshot = EditorFiles.read(target);
        Path first, second;
        while (true) {
            if (number == Long.MAX_VALUE) throw new IOException("Backup number exhausted");
            number++;
            first = companionBackups.resolve("config-" + number + ".yml");
            second = targetFolder.resolve("config-" + number + ".yml");
            // Reserve and write each copy. Completed copies survive any subsequent failure.
            try { backup(first, snapshot, target); } catch (FileAlreadyExistsException collision) { continue; }
            try { backup(second, snapshot, target); } catch (FileAlreadyExistsException collision) { continue; }
            break;
        }
        EditorFiles.replace(target, edited);
        if (!Arrays.equals(edited, EditorFiles.read(target))) throw new IOException("Configuration written, but persisted verification failed; backups retained");
        return new Path[]{first, second};
    }
}
