# Continuous integration

This repository follows the Studio CI standard in logdate-web `docs/ci.md`. Every job that can use
a Studio pool picks its runner with the shared selector from the Hypertext Studio self-hosted runner
standard: a private repository's run takes the Studio pool for its platform (`studio-linux` or
`studio-macos`), and a public repository's run takes a GitHub-hosted runner (`ubuntu-24.04-arm` or
`xcode-27`), where it costs nothing. This repository is public, so its runs start on hosted runners
at once and never wait on a pool. No job routes the others.

Jobs the pools can't run yet keep a hosted runner and say why in a `Studio platform gap` comment,
from the standard's list: Android builds and lint (aapt2 has no Linux ARM64 build), x86_64
emulator acceptance runs (KVM and sudo), and the Cloud Run deploy (a linux/amd64 image).

`.github/workflows/ci.yml` ends with the `required` job, the one check branch rules require. It
fails unless every other job passed, including `Workflow lint` (actionlint and shellcheck on every
workflow), and then fails on any warning annotation that `.github/ci-warnings-allowlist.json`
doesn't allow, as the standard's "Warnings fail CI" describes.
