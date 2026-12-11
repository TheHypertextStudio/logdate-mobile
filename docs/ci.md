# Continuous integration

LogDate runs on the shared Studio pipeline in
[TheHypertextStudio/release-engineering](https://github.com/TheHypertextStudio/release-engineering),
and its `docs/standard.md` is the source of truth. This repository holds `studio.yaml`, the canonical
`./run` launcher and the canonical `.github/workflows/studio.yml`. The conformance gate rejects any
other workflow, composite action, toolchain pin, lint configuration or release script here, so change
CI, the toolchain, lint rules and releases in that repository, never in this one.

`studio.yml` calls the standard `product.yml` on every pull request, every push to `main`, a schedule
and manual dispatches. `product.yml` runs the conformance gate first, then one lane per component in
`studio.yaml`. The `android` component runs ktlint with the shared configuration and then
`./gradlew check`. A push to `main` builds a signed candidate that goes to the Play internal track,
and promoting a reviewed candidate publishes it to production. The `server` component is the Cloud
Run service, and the scheduled health lane probes its production `/health` endpoint.

Runner selection, cancellation of superseded and closed pull request runs, caching, timeouts and
retries all live in `product.yml`.
