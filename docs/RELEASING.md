# Publishing on GitHub

The repository is ready to push to https://github.com/Pangolin69/TangleTree. Run these commands in the TangleTree folder.

```
git init
git add -A
git commit -m "TangleTree 1.0.0"
git branch -M main
git remote add origin https://github.com/Pangolin69/TangleTree.git
git push -u --force origin main
```

The repository on GitHub was created with a README and a licence in an initial commit, so a plain push is refused. `--force` replaces that commit with this one, which carries its own README and the same MIT licence. Use it only for this first push.

The push starts the test workflow (`.github/workflows/ci.yml`) on Windows, macOS and Linux. When it passes, tag the release to build the installers.

```
git tag v1.0.0
git push origin v1.0.0
```

The release workflow (`.github/workflows/release.yml`) then builds an `.msi`, a `.dmg` and a `.deb` with a bundled Java runtime and attaches them, with `TangleTree.jar`, to a GitHub release named after the tag. The installers are unsigned unless the signing secrets listed at the top of `release.yml` are set in the repository settings. Unsigned installers work, but Windows SmartScreen and macOS Gatekeeper warn on first start; the README section Installing, and the security warning on first start tells users how to proceed. The release also carries `SHA256SUMS.txt` with the checksum of every file.

For a later version, change the version in `TangleTree.java` (VERSION), `pom.xml`, `package.sh` and `CITATION.cff`, commit, and push a new tag.

To get a DOI for citation, connect the repository to Zenodo (zenodo.org, GitHub integration) before pushing the tag. Zenodo then archives every release and reads `CITATION.cff`.
