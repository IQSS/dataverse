### ARK Persistent Identifier Support via Third-Party SPI Plugin

Archival Resource Key (ARK) persistent identifiers are now supported in Dataverse via a third-party Service Provider Interface (SPI) plugin, [dataverse-ark](https://github.com/pinoyseoul/dataverse-ark). The plugin enables Dataverse installations to mint and resolve ARKs (including modern-form `https://n2t.net/ark:...` syntax via Name-to-Thing) through `dataverse.spi.pidproviders.directory` without modifying core Dataverse code. See the Installation Config Guide and API Apps Guide for details (PR #12934).
