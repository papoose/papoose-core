// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.reflection;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.function.BiConsumer;

/**
 * Calls one member of a class {@value #CALLS} times by reflection. The code that loads this class
 * is on the stack during the calls. The first argument of {@link #accept(String, Class)} is a
 * constant of this class that selects the member.
 */
public class ReflectionCaller implements BiConsumer<String, Class<?>> {
    /** The number of calls. The JVM generates an accessor class after 15 calls by default. */
    public static final int CALLS = 50;

    /** Selects the public constructor without parameters. */
    public static final String CONSTRUCTOR = "constructor";

    /** Selects the method {@code self}. */
    public static final String INSTANCE_METHOD = "instance method";

    /** Selects the method {@code constant}. */
    public static final String STATIC_METHOD = "static method";

    /** Selects the deserialization of an object. */
    public static final String DESERIALIZATION = "deserialization";

    /**
     * Calls the selected member of a class.
     *
     * @param member the constant that selects the member
     * @param target the class {@link ReflectionTarget}, from any class loader
     * @throws IllegalStateException if a call throws an exception
     */
    @Override
    public void accept(String member, Class<?> target) {
        try {
            Constructor<?> constructor = target.getConstructor();
            Object instance = constructor.newInstance();
            Method self = target.getMethod("self");
            Method constant = target.getMethod("constant");

            for (int i = 0; i < CALLS; i++) {
                switch (member) {
                    case CONSTRUCTOR:
                        constructor.newInstance();
                        break;
                    case INSTANCE_METHOD:
                        self.invoke(instance);
                        break;
                    case STATIC_METHOD:
                        constant.invoke(null);
                        break;
                    case DESERIALIZATION:
                        copy(instance);
                        break;
                    default:
                        throw new IllegalArgumentException(member);
                }
            }
        } catch (IOException | ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void copy(Object instance) throws IOException, ClassNotFoundException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(instance);
        }

        InputStream content = new ByteArrayInputStream(bytes.toByteArray());
        try (ObjectInputStream in = new TargetInputStream(content, instance.getClass())) {
            in.readObject();
        }
    }

    /** An object stream that reads objects of one class. */
    private static final class TargetInputStream extends ObjectInputStream {
        private final Class<?> target;

        TargetInputStream(InputStream content, Class<?> target) throws IOException {
            super(content);

            this.target = target;
        }

        @Override
        protected Class<?> resolveClass(ObjectStreamClass description) {
            return target;
        }
    }
}
