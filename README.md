# mpass

A small Java 17 Swing password vault. The sole runtime library is Bouncy Castle
(Argon2id); JUnit is used only for tests.

## Run

1. Install Java 17 or a newer JDK supported by Gradle. The project compiles
   with `--release 17`, so builds made on newer JDKs still target Java 17.
2. Copy `config.properties.example` to `config.properties` in the directory from
   which you launch the app. Edit the values as needed. Do not commit this file.
3. Run `./gradlew run`. On first run, create a vault and set a strong, unique
   master password of at least 12 characters. Later runs unlock the same file.

`./gradlew test` runs automated tests. `./gradlew installDist` produces a
distribution under `build/install/mpass`; launch its script **from the directory
containing your `config.properties`**. Configuration is loaded once at startup.

`./gradlew build` also produces the executable, self-contained
`build/libs/mpass-1.0.0-all.jar`. After placing `config.properties` in your
launch directory, run `java -jar /path/to/mpass-1.0.0-all.jar` with Java 17+.
The ordinary `mpass-1.0.0.jar` is **not** standalone.

| Property | Default | Meaning |
| --- | --- | --- |
| `vault.path` | `passwords.vault` | Vault path, relative to the config directory unless absolute |
| `clipboard.clear.seconds` | `30` | Clear the copied password after this many seconds, if unchanged |
| `lock.inactivity.seconds` | `300` | Lock after this many seconds without application input |
| `ui.scale` | `1.5` | Scale Swing fonts and preferred window sizes (0.75–3.0) |

Both timeouts must be between 1 and 86400 seconds. If your desktop already
scales Java applications, set `ui.scale=1.0` to avoid oversized controls. Restart
the app after changing configuration. Keep `config.properties`
free of secrets. The vault file is excluded from Git by `.gitignore` when its
extension is `.vault`; do not commit vaults under other names either.

## Use and security notes

- The entire vault payload is AES-256-GCM encrypted. Argon2id uses 64 MiB,
  three passes and one lane for newly created vaults; the salt and KDF settings
  are stored in the authenticated vault header. Back up the **vault file** to a
  trusted location, preferably after locking the app. There is no password
  recovery: losing the master password makes the vault inaccessible.
- Changes save immediately. Changing the master password requires the current
  password and re-encrypts the vault with a fresh salt; the previous file is
  retained if writing the replacement fails. Do not open and edit the same
  vault concurrently in multiple application instances.
- An open entry editor prevents automatic inactivity locking until it closes.
  Avoid leaving an editor open unattended. The manual Lock action in the editor
  confirms before discarding unfinished changes.
- Right-click an entry to copy its username or password; both use the
  configured clipboard timeout. If the clipboard is temporarily busy during
  clearing, the app retries five times at one-second intervals. The app clears
  its clipboard copy on timeout
  or lock **only if the clipboard
  still holds that exact value**. Other applications, clipboard managers, OS
  history, screenshots, memory dumps, and malware may retain passwords. Java
  strings and Swing controls cannot guarantee zeroization of all plaintext in
  memory; locking removes the app's active references and wipes its key array.
- In the entry editor, use **Generate** to create a random password of 8–256
  characters (24 by default). Generated passwords contain upper- and lowercase
  letters, digits, and symbols. Save the entry before closing the editor.
- Atomic file replacement is used where the filesystem supports it, with a
  non-atomic replacement fallback. Maintain separate backups against disk
  failure and corruption. The vault file has owner-only permissions on POSIX
  filesystems; protect your account and backups on other platforms.

## Manual desktop checks

On a desktop session, test: create and unlock; add/edit/delete a record and
arbitrary fields; search; change the master password and unlock with the new
one; generate passwords of several lengths; right-click entries to copy usernames and passwords and let the clipboard
expire; copy something else before expiry and
confirm it remains; wait for the inactivity lock; keep an editor open past the
timeout to confirm the timeout is paused; manually lock from the editor and
verify the confirmation dialog.
