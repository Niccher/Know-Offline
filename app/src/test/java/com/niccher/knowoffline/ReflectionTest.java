package com.niccher.knowoffline;

import org.junit.Test;
import java.lang.reflect.Method;

public class ReflectionTest {
    @Test
    public void testMethods() {
        try {
            Class<?> clazz = Class.forName("com.google.mediapipe.tasks.genai.llminference.LlmInference");
            System.out.println("=== METHODS OF LlmInference ===");
            for (Method m : clazz.getDeclaredMethods()) {
                System.out.println(m.toString());
            }
            
            System.out.println("=== INNER CLASSES OF LlmInference ===");
            for (Class<?> c : clazz.getDeclaredClasses()) {
                System.out.println(c.getName());
                for (Method m : c.getDeclaredMethods()) {
                    System.out.println("  " + m.toString());
                }
            }
        } catch (Throwable e) {
            System.out.println("MediaPipe native library not available in desktop JVM environment: " + e.getMessage());
        }
    }
}
