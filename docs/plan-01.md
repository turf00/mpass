# Plan

## Background

We want to create a Java based GUI app for storing passwords in a secure fashion. The app will be unlocked via a single master password.

## Requirements

R1. DB file is secure and cannot be easily unlocked by trying to crack it.
R2. An entry represents a password and can be stored in the file
R3. The app is a GUI app, not using JavaFX.
R4. Passwords, usernames and any key/value pairs can be stored associated with an entry.
R5. Passwords can be copied to the OS clipboard
R6. The clipboard will then be reset after a configurable time period.
R7. The config for the app will be controlled via a system properties file.
R8. The app allows new entries to be added and entries to be removed.
R9. The app allows entries to be edited and the password changed.
R10. Each entry has an associated name, username and passwords, as all as arbitrary key value pairs.
R11. App must target Java 17
R12. App must be fully tested.
R13. App must avoid dependencies if possible
