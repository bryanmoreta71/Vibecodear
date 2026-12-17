package com.vibecodear.projects.data

import com.vibecodear.projects.domain.ProjectRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class ProjectsModule {
    @Binds
    abstract fun repository(impl: RoomProjectRepository): ProjectRepository
}
