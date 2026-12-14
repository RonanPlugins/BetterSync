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
    private static long highest(Path directory, String stem, String extension) throws IOException {
        long max = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, stem + "-*" + extension)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (name.matches(java.util.regex.Pattern.quote(stem) + "-[0-9]+" + java.util.regex.Pattern.quote(extension))) {
                    try { max = Math.max(max, Long.parseLong(name.substring(stem.length()+1, name.length()-extension.length()))); }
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
        Files.createDirectories(targetFolder);
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            // There is no previous file to back up. CREATE_NEW never overwrites a concurrent creation.
            try (FileChannel channel = FileChannel.open(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.wrap(edited);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            if (!Arrays.equals(edited, EditorFiles.read(target))) throw new IOException("New configuration verification failed");
            return new Path[0];
        }
        if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Target must be a regular file");
        String name = target.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name, extension = dot > 0 ? name.substring(dot) : "";
        long number = Math.max(highest(targetFolder, stem, extension), highest(companionBackups, stem, extension));
        byte[] snapshot = EditorFiles.read(target);
        Path first, second;
        while (true) {
            if (number == Long.MAX_VALUE) throw new IOException("Backup number exhausted");
            number++;
            first = companionBackups.resolve(stem + "-" + number + extension);
            second = targetFolder.resolve(stem + "-" + number + extension);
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
