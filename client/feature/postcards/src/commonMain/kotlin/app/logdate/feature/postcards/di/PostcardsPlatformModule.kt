package app.logdate.feature.postcards.di

import org.koin.core.module.Module

/** Where finished images are kept, which differs by platform. */
expect val postcardsPlatformModule: Module
