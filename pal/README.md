# Smalt for PlayerAnimationLibrary

The part of the PlayerAnimationLibrary fork of Smalt that PlayerAnimationLibrary reaches: the JPEG XL codec, the PNG
codec and what they use, with every unreachable class and member removed, in the packages org.redlance.smalt.

This directory is a Maven project of its own, outside the reactor of Smalt. It takes the installed `smalt-core` and
`smalt-image` jars, removes with ProGuard what the members listed in `shrink.pro` do not reach, and packages the rest
as one jar without dependencies, `org.redlance.smalt:smalt`. Nothing is optimized: a method that stays has the
instructions it has in the two jars. The packages `com.github.auties00.smalt` are then renamed to
`org.redlance.smalt`, so that this part of a fork never stands in for Smalt, or clashes with it, where both are
loaded; `shrink.pro` runs before the renaming and uses the names of Smalt. The jar holds the license of Smalt and the
notices of the third-party projects its packages derive from, and no module descriptor; its automatic module name is
`org.redlance.smalt`. Its manifest names the commit of the fork it was built from.

## Building

Install the two jars and their parents, then build this project, from the root of the repository:

```
mvn -pl core,image -am install -DskipTests -Dsmalt.java.release=25
mvn -f pal/pom.xml clean install
```

ProGuard reads the modules of the JDK from `jmods`, so the JDK that runs Maven must ship that directory. The build
also runs `tools/notices/split-notices.py` with `python3`, and `git`.

## Publishing

The workflow `.github/workflows/pal.yml` publishes: run it by hand on the commit to publish, with `publish` checked;
unchecked, it builds the jar and keeps it with the run only. It installs the two jars and deploys this project, so
the jars shrunk are those of the commit the manifest names. The account of
`repo.redlance.org` is read from the environment, never from a file: the workflow takes the password from the secret
`REDLANCE_PASSWORD`. The same from a shell, on a committed tree, right after the two commands above:

```
MAVEN_USERNAME=... MAVEN_PASSWORD=... mvn -s pal/settings.xml -f pal/pom.xml clean deploy
```

A published version is not replaced: raise `version` in `pom.xml` for every change of the jars or of `shrink.pro`.

## Changing what stays

`shrink.pro` names the members PlayerAnimationLibrary calls, its tests included. When it starts to call another one,
its build fails with a missing symbol: add the member there. A member that is looked up by name at run time, as the
fields `ParallelBands` reaches through `VarHandle`s are, needs a rule of its own, since no call names it.

The notices follow the packages that stay, which change with `shrink.pro` and with the code of the fork. Every build
writes `tools/notices/pal-packages.tsv` and `pal/src/main/resources/META-INF/THIRD-PARTY-NOTICES` again from the jar
it has just shrunk, packages those notices, and fails when either file differs from the committed one: commit the
regenerated files and build again.
