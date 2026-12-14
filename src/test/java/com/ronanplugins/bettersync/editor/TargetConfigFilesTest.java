package com.ronanplugins.bettersync.editor;
import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
public class TargetConfigFilesTest {
    private byte[] bytes(String value) { return value.getBytes(StandardCharsets.UTF_8); }
    @Test public void backsUpCurrentFileInBothFoldersAndAlwaysOverwrites() throws Exception {
        Path root=Files.createTempDirectory("target-save"), target=Files.createDirectories(root.resolve("Essentials")).resolve("config.yml"), backups=root.resolve("BetterEditor/backups/essentialsx");
        Files.write(target,bytes("intervening change"));
        Path[] first=TargetConfigFiles.save(target,backups,bytes("edited"));
        assertArrayEquals(bytes("intervening change"),Files.readAllBytes(first[0]));
        assertArrayEquals(Files.readAllBytes(first[0]),Files.readAllBytes(first[1]));
        assertArrayEquals(bytes("edited"),Files.readAllBytes(target));
        Path[] second=TargetConfigFiles.save(target,backups,bytes("next"));
        assertEquals("config-2.yml",second[0].getFileName().toString());
        assertArrayEquals(bytes("intervening change"),Files.readAllBytes(first[0]));
    }
    @Test public void backupFailureLeavesLiveFileUntouched() throws Exception {
        Path root=Files.createTempDirectory("target-failure"), target=root.resolve("config.yml"), blocked=root.resolve("blocked");
        Files.write(target,bytes("original")); Files.write(blocked,bytes("not a directory"));
        try { TargetConfigFiles.save(target,blocked.resolve("backups"),bytes("edited")); fail(); } catch(java.io.IOException expected) { }
        assertArrayEquals(bytes("original"),Files.readAllBytes(target));
    }

    @Test public void fileNamesHaveIndependentBackupSequencesAndMissingFilesCanBeCreated() throws Exception {
        Path root=Files.createTempDirectory("target-files"), backups=root.resolve("backups");
        for(String name:new String[]{"kits.yml","motd.txt","messages_en.properties"}) {
            Path target=root.resolve(name);
            assertEquals(0,TargetConfigFiles.save(target,backups,bytes("first")).length);
            Path[] saved=TargetConfigFiles.save(target,backups,bytes("second"));
            int dot=name.lastIndexOf('.');
            assertEquals(name.substring(0,dot)+"-1"+name.substring(dot),saved[0].getFileName().toString());
            assertArrayEquals(bytes("first"),Files.readAllBytes(saved[0]));
            assertArrayEquals(bytes("first"),Files.readAllBytes(saved[1]));
        }
    }
}
