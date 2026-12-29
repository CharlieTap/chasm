package com.tap.chasm.imports

import com.test.chasm.Mixer

internal class AudioImports : Mixer.Audio {

    context(instance: Mixer)
    override fun audioWrite(sample: Int) {
        println("Writing sample $sample")
    }

    context(instance: Mixer)
    override fun flush() {
        println("Flushing audio")
    }
}

internal class VideoImports : Mixer.Video {

    context(instance: Mixer)
    override fun videoWrite(frame: Int) {
        println("Writing frame $frame")
    }
}

internal class MixerImports(
    audio: Mixer.Audio,
    video: Mixer.Video,
) : Mixer.Imports,
    Mixer.Audio by audio,
    Mixer.Video by video
