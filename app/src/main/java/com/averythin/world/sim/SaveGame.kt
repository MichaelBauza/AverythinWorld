package com.averythin.world.sim

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

object SaveGame {
    fun save(world: World, file: File) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        ObjectOutputStream(BufferedOutputStream(FileOutputStream(tmp))).use { it.writeObject(world) }
        if (file.exists()) file.delete()
        tmp.renameTo(file)
    }

    fun load(file: File): World? {
        if (!file.exists()) return null
        return try {
            ObjectInputStream(BufferedInputStream(FileInputStream(file))).use { it.readObject() as World }
        } catch (e: Exception) {
            null
        }
    }
}
