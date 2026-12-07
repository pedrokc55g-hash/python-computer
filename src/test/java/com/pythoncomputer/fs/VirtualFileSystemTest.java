package com.pythoncomputer.fs;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VirtualFileSystemTest {

    @Test
    void testCrudAndNestedDirectories() {
        VirtualFileSystem vfs = new VirtualFileSystem();
        assertTrue(vfs.writeFile("projetos/robo/main.py", "print('oi')"));
        assertTrue(vfs.exists("projetos"));
        assertTrue(vfs.isDir("projetos/robo"));
        assertEquals("print('oi')", vfs.readFile("projetos/robo/main.py"));

        assertTrue(vfs.rename("projetos/robo", "projetos/bot"));
        assertFalse(vfs.exists("projetos/robo"));
        assertEquals("print('oi')", vfs.readFile("projetos/bot/main.py"));

        assertTrue(vfs.delete("projetos"));
        assertFalse(vfs.exists("projetos/bot/main.py"));
    }

    @Test
    void testPathTraversalSanitization() {
        VirtualFileSystem vfs = new VirtualFileSystem();
        vfs.writeFile("../../etc/passwd", "safe");
        assertEquals("safe", vfs.readFile("etc/passwd"));
        assertEquals(List.of("etc/"), vfs.list(""));
    }

    @Test
    void testNewVfsIsEmpty() {
        assertTrue(new VirtualFileSystem().isEmpty());
    }
}
