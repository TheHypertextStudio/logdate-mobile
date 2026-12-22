package app.logdate.feature.postcards.di

import org.koin.core.module.Module

/**
 * Where finished images are kept and how picture shapes are read, which differ by platform.
 */
expect val postcardsPlatformModule: Module
