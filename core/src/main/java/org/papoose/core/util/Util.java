// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.papoose.core.FatalError;
import org.papoose.core.Papoose;
import org.papoose.core.descriptions.Extension;
import org.papoose.core.descriptions.Resolution;
import org.papoose.core.descriptions.Visibility;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Static methods that the framework uses to parse manifest headers, call methods by reflection, and
 * work with streams, names, and combinations.
 */
public final class Util {
    private static final String CLASS_NAME = Util.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);

    /**
     * Returns the name of a bundle state, for example {@code "ACTIVE"}. For a value that is not a
     * bundle state, this method returns {@code "UNKNOWN"}.
     *
     * @param state the bundle state, as a constant of {@link Bundle}
     * @return the name of the bundle state
     */
    public static String bundleStateToString(int state) {
        switch (state) {
            case Bundle.INSTALLED:
                return "INSTALLED";
            case Bundle.STARTING:
                return "STARTING";
            case Bundle.ACTIVE:
                return "ACTIVE";
            case Bundle.STOPPING:
                return "STOPPING";
            case Bundle.RESOLVED:
                return "RESOLVED";
            case Bundle.UNINSTALLED:
                return "UNINSTALLED";
            default:
                break;
        }
        return "UNKNOWN";
    }

    /**
     * Copies all bytes from an input stream to an output stream. This method does not close the
     * streams.
     *
     * @param input the stream to read from
     * @param output the stream to write to
     * @throws IOException if a read or a write fails
     */
    public static void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[4096];
        int len;

        while ((len = input.read(buffer)) != -1) {
            output.write(buffer, 0, len);
        }
    }

    /**
     * Reads all bytes of an input stream. This method does not close the stream.
     *
     * @param input the stream to read from
     * @return the bytes of the stream
     * @throws IOException if a read fails
     */
    public static byte[] readAll(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        copy(input, output);

        return output.toByteArray();
    }

    /**
     * Closes a closeable. If the closeable is {@code null}, this method does nothing. This method
     * logs an {@link IOException} as a warning and does not throw it.
     *
     * @param closeable the closeable to close, or {@code null}
     */
    public static void close(Closeable closeable) {
        try {
            if (closeable != null) {
                closeable.close();
            }
        } catch (IOException ioe) {
            LOGGER.log(Level.WARNING, "Problems closing closeable", ioe);
        }
    }

    /**
     * Calls the setter of a property on an object.
     *
     * <p>The name of the setter is {@code set} followed by the property name with an uppercase
     * first letter. This method removes each hyphen in the property name and changes the next
     * letter to uppercase. The class of the object must declare the setter. The parameter type of
     * the setter must be the class of the value, or a superclass or an interface of that class.
     *
     * @param pojo the object that declares the setter
     * @param property the name of the property
     * @param value the value to set
     * @return {@code true} if this method called the setter, or {@code false} if it found no setter
     *     or the call failed
     */
    public static boolean callSetter(Object pojo, String property, Object value) {
        try {
            String methodName = constructMethodName(property);
            Method method = getDeclaredMethod(methodName, pojo.getClass(), value.getClass());

            if (method == null) {
                LOGGER.warning(
                        methodName
                                + "("
                                + value.getClass()
                                + ") not found on class "
                                + pojo.getClass());
                return false;
            }

            method.setAccessible(true);
            method.invoke(pojo, value);

            return true;
        } catch (IllegalAccessException iae) {
            LOGGER.log(Level.WARNING, "Problems calling setter", iae);
        } catch (InvocationTargetException ite) {
            LOGGER.log(Level.WARNING, "Problems calling setter", ite);
        } catch (SecurityException se) {
            LOGGER.log(Level.WARNING, "Problems calling setter", se);
        }

        return false;
    }

    private static Method getDeclaredMethod(
            String name, Class<?> pojoClass, Class<?> propertyClass) {
        if (propertyClass == null) {
            return null;
        }

        try {
            Method method = pojoClass.getDeclaredMethod(name, propertyClass);

            return method;
        } catch (NoSuchMethodException e) {
            if (LOGGER.isLoggable(Level.FINE)) {
                LOGGER.fine(
                        pojoClass + " does not have method " + name + "(" + propertyClass + ")");
            }

            Method method;
            for (Class<?> iface : propertyClass.getInterfaces()) {
                if (LOGGER.isLoggable(Level.FINE)) {
                    LOGGER.fine("Searching interface " + iface);
                }

                if ((method = getDeclaredMethod(name, pojoClass, iface)) != null) {
                    return method;
                }
            }

            method = getDeclaredMethod(name, pojoClass, propertyClass.getSuperclass());

            return method;
        }
    }

    private static String constructMethodName(String property) {
        if (property.contains("-")) {
            StringBuilder builder = new StringBuilder("set");
            int pointer = 0;

            builder.append(property.substring(0, 1).toUpperCase());

            while (++pointer < property.length()) {
                char c = property.charAt(pointer);

                if (c == '-') {
                    builder.append(property.substring(++pointer, pointer + 1).toUpperCase());
                } else {
                    builder.append(c);
                }
            }

            return builder.toString();
        } else {
            return "set" + property.substring(0, 1).toUpperCase() + property.substring(1);
        }
    }

    /**
     * Returns whether each dot-separated part of a package name is a Java identifier.
     *
     * @param path the package name
     * @return {@code true} if each part is a Java identifier, otherwise {@code false}
     * @see #isJavaIdentifier(String)
     */
    public static boolean isValidPackageName(String path) {
        for (String token : path.split("\\.")) {
            if (!isJavaIdentifier(token)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Parse the class/resource name which may have any number of wildcards.
     *
     * @param name the class/resource name
     * @return an array of strings split on wildcard, "*", boundaries
     */
    public static String[] parseNameAndValidate(String name) {
        assert name != null;

        if ("*".equals(name)) {
            return new String[] {""};
        }

        List<String> values = new ArrayList<>();
        StringBuilder builder = new StringBuilder();
        int pointer = 0;
        char c;

        for (int i = 0; i < name.length(); i++) {
            c = name.charAt(pointer);

            switch (c) {
                case '*':
                    {
                        pointer++;
                        values.add(builder.toString());
                        builder = new StringBuilder();
                        break;
                    }
                default:
                    {
                        pointer++;
                        builder.append(c);
                    }
            }
        }

        values.add(builder.toString());

        return values.toArray(new String[values.size()]);
    }

    /**
     * Joins the parts of a name into one string. This method replaces each empty part with {@code
     * "*"}.
     *
     * @param parts the parts of the name
     * @return the joined name
     */
    public static String encodeName(String[] parts) {
        StringBuilder builder = new StringBuilder();

        for (String part : parts) {
            if (part.length() == 0) {
                builder.append("*");
            } else {
                builder.append(part);
            }
        }
        return builder.toString();
    }

    /**
     * Returns whether a token is a Java identifier. A Java identifier is not empty, starts with a
     * Java identifier start character, and contains only Java identifier part characters after
     * that.
     *
     * @param token the token to test
     * @return {@code true} if the token is a Java identifier, otherwise {@code false}
     */
    public static boolean isJavaIdentifier(String token) {
        assert token != null;

        if (token.length() == 0) {
            return false;
        }

        if (!Character.isJavaIdentifierStart(token.charAt(0))) {
            return false;
        }
        for (int j = 1; j < token.length(); j++) {
            if (!Character.isJavaIdentifierPart(token.charAt(j))) {
                return false;
            }
        }

        return true;
    }

    /**
     * Split a string on <i>pattern</i>, making sure that we do not split on quoted sections. Inside
     * quotes, a backslash escapes the next character.
     *
     * @param string the string to be split
     * @param pattern the characters to split on
     * @return an array if split sections
     */
    public static String[] split(String string, String pattern) {
        assert string != null;
        assert pattern != null;

        List<String> list = new ArrayList<>(1);
        StringBuilder builder = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < string.length(); i++) {
            if (!inQuotes && match(pattern, string, i)) {
                list.add(builder.toString());
                builder = new StringBuilder();
                i += pattern.length() - 1;
            } else if (inQuotes && string.charAt(i) == '\\' && i + 1 < string.length()) {
                builder.append(string, i, i + 2);
                i++;
            } else if (string.charAt(i) == '"') {
                inQuotes = !inQuotes;
                builder.append(string.charAt(i));
            } else {
                builder.append(string.charAt(i));
            }
        }

        list.add(builder.toString());

        return list.toArray(new String[list.size()]);
    }

    /**
     * Returns whether a string contains a pattern at a given index.
     *
     * @param pattern the characters to find
     * @param string the string to search
     * @param start the index in the string where the pattern must start
     * @return {@code true} if the pattern starts at the index, otherwise {@code false}
     */
    public static boolean match(String pattern, String string, int start) {
        assert pattern != null;
        assert string != null;

        int j = 0;
        for (int i = start; i < string.length() && j < pattern.length(); i++, j++) {
            if (pattern.charAt(j) != string.charAt(i)) {
                return false;
            }
        }
        return j == pattern.length();
    }

    /**
     * Reads a symbolic name from a string and returns the string.
     *
     * @param string the symbolic name
     * @return the given string
     */
    public static String checkSymbolName(String string) {
        assert string != null;

        new State(string).eatSymbolName();
        return string;
    }

    /**
     * Parses a header clause. This method discards the paths of the clause.
     *
     * @param string the header clause
     * @param pojo the object that receives the directives through its setters
     * @param parameters the map that receives the attributes
     * @param preventDuplicates {@code true} to reject an attribute key that occurs more than once
     * @throws BundleException if the header clause is not valid
     * @see #parseParameters(String, Object, Map, boolean, Set)
     */
    public static void parseParameters(
            String string, Object pojo, Map<String, Object> parameters, boolean preventDuplicates)
            throws BundleException {
        parseParameters(string, pojo, parameters, preventDuplicates, new HashSet<>(0));
    }

    /**
     * Parses a header clause into paths, attributes, and directives. A {@code ;} separates the
     * parts of the clause.
     *
     * <ul>
     *   <li>A path goes into the set of paths. This method changes a path of {@code *} to an empty
     *       string, and removes the {@code *} from a path that ends with {@code .*}.
     *   <li>An attribute has the form {@code key=value} and goes into the map of parameters.
     *   <li>A directive has the form {@code key:=value}. This method gives each directive to the
     *       object through {@link #callSetter(Object, String, Object)}.
     * </ul>
     *
     * <p>This method changes the values of some directives before it calls the setter. The {@code
     * visibility}, {@code resolution}, and {@code extension} directives become enum constants. The
     * {@code uses} directive becomes a set of package names. The {@code mandatory} directive
     * becomes a list of attribute names. The {@code include} and {@code exclude} directives become
     * lists of names that {@link #parseNameAndValidate(String)} splits.
     *
     * @param string the header clause
     * @param pojo the object that receives the directives through its setters
     * @param parameters the map that receives the attributes
     * @param preventDuplicates {@code true} to reject an attribute key that occurs more than once
     * @param paths the set that receives the paths
     * @throws BundleException if a path has a {@code *} in a position that is not valid, if a
     *     directive key occurs more than once, if {@code preventDuplicates} is {@code true} and an
     *     attribute key occurs more than once, if a {@code uses} directive names a package that is
     *     not valid, or if the clause has a syntax error
     */
    public static void parseParameters(
            String string,
            Object pojo,
            Map<String, Object> parameters,
            boolean preventDuplicates,
            Set<String> paths)
            throws BundleException {
        parseParameters(string, pojo, parameters, preventDuplicates, paths, new HashSet<>());
    }

    /**
     * Parses a header clause into paths, attributes, and directives, and collects the directive
     * names. This method parses the clause as {@link #parseParameters(String, Object, Map, boolean,
     * Set)} does.
     *
     * @param string the header clause
     * @param pojo the object that receives the directives through its setters
     * @param parameters the map that receives the attributes
     * @param preventDuplicates {@code true} to reject an attribute key that occurs more than once
     * @param paths the set that receives the paths
     * @param directiveNames an empty set that receives the name of each directive of the clause
     * @throws BundleException if the header clause is not valid
     */
    public static void parseParameters(
            String string,
            Object pojo,
            Map<String, Object> parameters,
            boolean preventDuplicates,
            Set<String> paths,
            Set<String> directiveNames)
            throws BundleException {
        assert string != null;
        assert pojo != null;
        assert parameters != null;

        Set<String> parameterKeys = new HashSet<>();
        Set<String> argumentKeys = directiveNames;
        State state = new State(string);

        while (true) {
            state.eatWhitespace();

            String token = state.eatToken();

            if ("*".equals(token)) {
                token = "";
            } else if (token.endsWith(".*")) {
                token = token.substring(0, token.length() - 1);
            }
            if (token.contains("*")) {
                throw new BundleException("Package name not properly wildcarded");
            }

            state.eatWhitespace();

            if (state.isComplete()) {
                paths.add(token);
                return;
            }

            switch (state.peek()) {
                case '=':
                    {
                        state.eat(1);
                        state.eatWhitespace();

                        String argument = state.eatArgument();

                        if (parameterKeys.contains(token)) {
                            if (preventDuplicates) {
                                throw new BundleException("Duplicate parameter key: " + token);
                            } else {
                                parameters.put(token, parameters.get(token) + "," + argument);
                            }
                        } else {
                            parameterKeys.add(token);
                        }

                        parameters.put(token, argument);

                        break;
                    }
                case ':':
                    {
                        state.eat(1);
                        state.eat("=");
                        state.eatWhitespace();

                        if (argumentKeys.contains(token)) {
                            throw new BundleException("Duplicate argument key: " + token);
                        } else {
                            argumentKeys.add(token);
                        }

                        Object argument = state.eatArgument();

                        if ("visibility".equals(token)) {
                            argument = Visibility.valueOf(((String) argument).toUpperCase());
                        } else if ("resolution".equals(token)) {
                            argument = Resolution.valueOf(((String) argument).toUpperCase());
                        } else if ("extension".equals(token)) {
                            argument = Extension.valueOf(((String) argument).toUpperCase());
                        } else if ("uses".equals(token)) {
                            String[] packageNames = ((String) argument).split(",");
                            Set<String> set = new HashSet<>(packageNames.length);

                            for (String packageName : packageNames) {
                                if (!isValidPackageName(packageName)) {
                                    throw new BundleException(
                                            "Malformed package name: " + packageName);
                                }
                                set.add(packageName);
                            }

                            argument = set;
                        } else if ("mandatory".equals(token)) {
                            String[] attributes = ((String) argument).split(",");
                            List<String> list = new ArrayList<>(attributes.length);

                            list.addAll(Arrays.asList(attributes));

                            argument = list;
                        } else if ("include".equals(token)) {
                            String[] names = ((String) argument).split(",");
                            List<String[]> list = new ArrayList<>(names.length);

                            for (String name : names) {
                                list.add(parseNameAndValidate(name));
                            }

                            argument = list;
                        } else if ("exclude".equals(token)) {
                            String[] names = ((String) argument).split(",");
                            List<String[]> list = new ArrayList<>(names.length);

                            for (String name : names) {
                                list.add(parseNameAndValidate(name));
                            }

                            argument = list;
                        }

                        callSetter(pojo, token, argument);

                        break;
                    }
                case ';':
                    {
                        paths.add(token);

                        break;
                    }
                default:
                    throw new BundleException("misformatted parameter/path");
            }

            state.eatWhitespace();

            if (state.isComplete()) {
                return;
            }

            state.eat(";");
        }
    }

    /**
     * Parses lazy activation directives and gives each directive to an object through {@link
     * #callSetter(Object, String, Object)}. A directive has the form {@code key:=value}. A {@code
     * ;} separates two directives. The string must contain one or more directives, and must not end
     * with a {@code ;}. The {@code include} and {@code exclude} directives become sets of package
     * names. The method ignores white space around each package name.
     *
     * @param string the directives
     * @param pojo the object that receives the directives through its setters
     * @throws BundleException if a directive key occurs more than once, if a package name is not
     *     valid, or if the string has a syntax error
     */
    public static void parseLazyActivationDescription(String string, Object pojo)
            throws BundleException {
        assert string != null;
        assert pojo != null;

        Set<String> argumentKeys = new HashSet<>();
        State state = new State(string);

        while (true) {
            state.eatWhitespace();

            String token = state.eatToken();

            state.eatWhitespace();

            if (state.isComplete()) {
                throw new BundleException("Expected a directive in " + string);
            }

            switch (state.peek()) {
                case ':':
                    {
                        state.eat(1);
                        state.eat("=");
                        state.eatWhitespace();

                        if (argumentKeys.contains(token)) {
                            throw new BundleException("Duplicate argument key: " + token);
                        } else {
                            argumentKeys.add(token);
                        }

                        Object argument = state.eatArgument();

                        if ("include".equals(token)) {
                            String[] packageNames = ((String) argument).split(",");
                            Set<String> set = new HashSet<>(packageNames.length);

                            for (String element : packageNames) {
                                String packageName = element.trim();
                                if (!isValidPackageName(packageName)) {
                                    throw new BundleException(
                                            "Malformed package name: " + packageName);
                                }
                                set.add(packageName);
                            }

                            argument = set;
                        } else if ("exclude".equals(token)) {
                            String[] packageNames = ((String) argument).split(",");
                            Set<String> set = new HashSet<>(packageNames.length);

                            for (String element : packageNames) {
                                String packageName = element.trim();
                                if (!isValidPackageName(packageName)) {
                                    throw new BundleException(
                                            "Malformed package name: " + packageName);
                                }
                                set.add(packageName);
                            }

                            argument = set;
                        }

                        callSetter(pojo, token, argument);

                        break;
                    }
                default:
                    throw new BundleException("misformatted directives");
            }

            state.eatWhitespace();

            if (state.isComplete()) {
                return;
            }

            state.eat(";");
        }
    }

    /**
     * Returns whether a string matches a value. If the value is a {@code String}, the string must
     * be equal to the value. If the value is a {@code String[]}, this method calls {@link
     * #match(String[], String)}. For any other value, this method returns {@code false}.
     *
     * @param value the value to match against
     * @param test the string to test
     * @return {@code true} if the string matches the value, otherwise {@code false}
     */
    public static boolean match(Object value, String test) {
        if (value instanceof String) {
            return test.equals(value);
        } else if (value instanceof String[]) {
            return match((String[]) value, test);
        }
        return false;
    }

    /**
     * Returns whether a string matches a wildcard name. The values are the parts of the name
     * between the {@code *} wildcards, as {@link #parseNameAndValidate(String)} returns them.
     *
     * @param values the parts of the wildcard name
     * @param test the string to test
     * @return {@code true} if the string matches the wildcard name, otherwise {@code false}
     */
    public static boolean match(String[] values, String test) {
        if (values.length == 1) {
            return values[0].length() == 0 || test.equals(values[0]);
        }

        if (!values[0].regionMatches(0, test, 0, values[0].length())) {
            return false;
        }

        int pointer = values[0].length();

        done:
        for (int i = 1; i < values.length - 1; i++) {
            int length = values[i].length();
            int limit = test.length() - length;
            while (pointer <= limit) {
                if (values[i].regionMatches(0, test, pointer++, length)) {
                    pointer += values[i].length() - 1;
                    continue done;
                }
            }
            return false;
        }

        return test.substring(pointer).endsWith(values[values.length - 1]);
    }

    /**
     * Calls the public {@code start(Papoose)} method of an object.
     *
     * @param pojo the object to start
     * @param framework the framework instance to give to the method
     * @throws NoSuchMethodException if the object has no public {@code start(Papoose)} method
     * @throws IllegalAccessException if the method is not accessible
     * @throws InvocationTargetException if the method throws an exception
     */
    public static void callStart(Object pojo, Papoose framework)
            throws NoSuchMethodException, IllegalAccessException, InvocationTargetException {
        Class<?> pojoClass = pojo.getClass();
        Method startMethod = pojoClass.getMethod("start", Papoose.class);
        startMethod.invoke(pojo, framework);
    }

    /**
     * Calls the public {@code stop()} method of an object.
     *
     * @param pojo the object to stop
     * @throws NoSuchMethodException if the object has no public {@code stop()} method
     * @throws IllegalAccessException if the method is not accessible
     * @throws InvocationTargetException if the method throws an exception
     */
    public static void callStop(Object pojo)
            throws NoSuchMethodException, IllegalAccessException, InvocationTargetException {
        Class<?> pojoClass = pojo.getClass();
        Method stopMethod = pojoClass.getMethod("stop");
        stopMethod.invoke(pojo);
    }

    private static class State {
        private final String string;
        private int pointer = 0;

        State(String string) {
            assert string != null;

            this.string = string;
        }

        public char peek() {
            return string.charAt(pointer);
        }

        public void eat(int amount) {
            pointer += amount;
        }

        public void eat(String pattern) throws BundleException {
            if (!string.startsWith(pattern, pointer)) {
                throw new BundleException("Expected '" + pattern + "' in " + string);
            }
            pointer += pattern.length();
        }

        public void eatWhitespace() {
            while (pointer < string.length() && Character.isWhitespace(string.charAt(pointer))) {
                pointer++;
            }
        }

        public boolean isComplete() {
            return !(pointer < string.length());
        }

        public String eatToken() {
            StringBuilder builder = new StringBuilder();
            char c;

            while (pointer < string.length() && isValidTokenChar(c = string.charAt(pointer))) {
                pointer++;
                builder.append(c);
            }

            return builder.toString();
        }

        public String eatArgument() throws BundleException {
            if (!isComplete() && peek() == '"') {
                eat(1);

                StringBuilder builder = new StringBuilder();
                try {
                    char c;

                    while (isValidArgumentChar(c = string.charAt(pointer))) {
                        if (c == '\\') {
                            eat(1);
                            c = string.charAt(pointer);
                        }

                        builder.append(c);
                        pointer++;
                    }

                    eat("\"");
                } catch (StringIndexOutOfBoundsException sioobe) {
                    throw new BundleException("Invalid argument in " + string);
                }

                return builder.toString();
            } else {
                String token = eatToken();

                if (token.isEmpty()) {
                    throw new BundleException("Expected a value in " + string);
                }

                return token;
            }
        }

        public void eatSymbolName() {
            eatWhitespace();

            eatToken();

            if (isComplete()) {
                return;
            }

            while (peek() == '.') {
                eat(1);
                eatToken();
                if (isComplete()) {
                    return;
                }
            }
        }

        private boolean isValidTokenChar(char c) {
            return Character.isLetterOrDigit(c)
                    || c == '_'
                    || c == '-'
                    || c == '.'
                    || c == ','
                    || c == '*';
        }

        private boolean isValidArgumentChar(char c) {
            return c != '"' && c != 0x0D && c != 0x0A && c != 0x00;
        }

        public String toString() {
            return string.substring(Math.min(pointer, string.length() - 1));
        }
    }

    /**
     * Returns a copy of a string. In the copy, this method replaces each {@code /} with {@link
     * File#separatorChar}.
     *
     * @param src the string to convert
     * @return the converted string
     */
    public static String strip(String src) {
        StringBuilder builder = new StringBuilder();

        for (char c : src.toCharArray()) {
            switch (c) {
                case '/':
                    {
                        builder.append(File.separatorChar);
                        break;
                    }
                default:
                    builder.append(c);
            }
        }

        return builder.toString();
    }

    /**
     * Makes sure that the JVM can create URLs with the {@code codesource} protocol. If the JVM
     * cannot create such a URL, this method adds {@code org.papoose.core.protocols} to the {@code
     * java.protocol.handler.pkgs} system property.
     *
     * @throws FatalError if the JVM still cannot create a {@code codesource} URL
     */
    public static void ensureUrlHandling() {
        try {
            new URL("codesource://1:0@org.papoose.framework.0");

            LOGGER.finest("Handler for codesource protocol found");
        } catch (MalformedURLException e) {
            LOGGER.finest("Handler for codesource protocol not found");

            String prefixes = System.getProperty("java.protocol.handler.pkgs");

            if (prefixes == null) {
                prefixes = "org.papoose.core.protocols";
            } else {
                prefixes = prefixes + "|org.papoose.core.protocols";
            }

            if (LOGGER.isLoggable(Level.FINEST)) {
                LOGGER.finest("java.protocol.handler.pkgs: " + prefixes);
            }

            System.setProperty("java.protocol.handler.pkgs", prefixes);

            try {
                new URL("codesource://1:0@org.papoose.framework-0");

                LOGGER.finest("Handler for codesource protocol found");
            } catch (MalformedURLException mue) {
                LOGGER.severe("Unable to pick up Papoose protocol handlers");

                throw new FatalError("Unable to pick up Papoose protocol handlers", mue);
            }
        }
    }

    /**
     * Returns all combinations of the elements of a list. The iterator first returns the
     * combination of all elements. After that, the iterator returns the combinations of each
     * smaller size, down to size zero. The combination of size zero is the empty list. The {@code
     * remove} method of the iterator throws {@link UnsupportedOperationException}.
     *
     * @param <T> the element type
     * @param set the elements to combine
     * @return the combinations, from the largest size to the empty list
     */
    public static <T> Iterable<List<T>> combinations(final List<T> set) {
        final List<T> list = new ArrayList<>(set);
        return new Iterable<List<T>>() {
            public Iterator<List<T>> iterator() {
                return new Iterator<List<T>>() {
                    int i = set.size();
                    Iterator<List<T>> iterator = combinations(list, i);

                    public boolean hasNext() {
                        return i > 0 || iterator.hasNext();
                    }

                    public List<T> next() {
                        try {
                            return iterator.next();
                        } catch (NoSuchElementException e) {
                            return (iterator = combinations(list, --i)).next();
                        }
                    }

                    public void remove() {
                        throw new UnsupportedOperationException();
                    }
                };
            }
        };
    }

    /**
     * Returns an iterator over all combinations of a given size of the elements of a list. The
     * elements in each combination keep their order in the list. The {@code next} method of the
     * iterator throws {@link NoSuchElementException} when no combinations remain. The {@code
     * remove} method of the iterator throws {@link UnsupportedOperationException}.
     *
     * @param <T> the element type
     * @param list the elements to combine
     * @param z the number of elements in each combination
     * @return the iterator over the combinations
     */
    public static <T> Iterator<List<T>> combinations(final List<T> list, final int z) {
        return new Iterator<List<T>>() {
            private final int n = list.size();
            private final int r = z;
            private final int[] indexes = new int[z];
            private final BigInteger total;
            private BigInteger numLeft;

            {
                BigInteger nFact = getFactorial(n);
                BigInteger rFact = getFactorial(r);
                BigInteger nminusrFact = getFactorial(n - r);

                total = nFact.divide(rFact.multiply(nminusrFact));

                for (int i = 0; i < indexes.length; i++) {
                    indexes[i] = i;
                }

                numLeft = new BigInteger(total.toString());
            }

            public boolean hasNext() {
                return numLeft.compareTo(BigInteger.ZERO) == 1;
            }

            public List<T> next() {
                if (numLeft.compareTo(BigInteger.ZERO) != 1) {
                    throw new NoSuchElementException();
                } else if (numLeft.equals(total)) {
                    numLeft = numLeft.subtract(BigInteger.ONE);
                } else {
                    int i = r - 1;
                    while (indexes[i] == n - r + i) {
                        i--;
                    }
                    indexes[i] = indexes[i] + 1;
                    for (int j = i + 1; j < r; j++) {
                        indexes[j] = indexes[i] + j - i;
                    }

                    numLeft = numLeft.subtract(BigInteger.ONE);
                }

                List<T> result = new ArrayList<>(indexes.length);

                for (int index : indexes) {
                    result.add(list.get(index));
                }

                return result;
            }

            public void remove() {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static BigInteger getFactorial(int n) {
        BigInteger fact = BigInteger.ONE;

        for (int i = n; i > 1; i--) {
            fact = fact.multiply(BigInteger.valueOf(i));
        }

        return fact;
    }

    private Util() {}
}
