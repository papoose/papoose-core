Papoose OSGi Framework
=====
<em>An OSGi Framework implementation.</em>

[![Build](https://github.com/papoose/papoose-core/actions/workflows/build.yml/badge.svg)](https://github.com/papoose/papoose-core/actions/workflows/build.yml)
[![TCK](https://img.shields.io/endpoint?url=https://papoose.github.io/papoose-tck/papoose-core/tck.json)](https://github.com/papoose/papoose-tck/blob/gh-pages/papoose-core/STATUS.md)
[![Coverage Status](https://coveralls.io/repos/github/papoose/papoose-core/badge.svg?branch=master)](https://coveralls.io/github/papoose/papoose-core?branch=master)

Papoose is an open source implementation of OSGi R4 Service Platform licensed under the Apache License 2.0.

### Storage Directory ###

The file store is the default store. It keeps the installed bundles in the `papoose` subdirectory of the directory that the `org.osgi.framework.storage` property names. If the property has no value, the file store uses the current directory.

The storage directory must be a trusted location. Give write access only to trusted users and processes. A process with write access can change the code that the framework loads, and the signature of a bundle does not prevent all such changes.

### More Resources ###

*  Discuss Papoose at [https://groups.google.com/g/papoose-r4](https://groups.google.com/g/papoose-r4)
*  Learn even more at [https://www.papoose-r4.org](https://www.papoose-r4.org)
*  Check out code at [https://github.com/papoose/papoose-core](https://github.com/papoose/papoose-core)
