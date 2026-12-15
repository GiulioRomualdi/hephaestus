# GraphQL documents are read with Class.getResourceAsStream("/graphql/..."); R8 keeps Java
# resources, and the repository class itself is referenced directly, so no extra rules are needed.
# Keep line numbers for readable stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
