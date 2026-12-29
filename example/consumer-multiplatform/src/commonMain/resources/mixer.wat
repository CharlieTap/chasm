(module
 (import "audio" "write" (func $audio_write (param i32)))
 (import "audio" "flush" (func $flush))
 (import "video" "write" (func $video_write (param i32)))
 (func (export "run")
  (call $audio_write (i32.const 1))
  (call $video_write (i32.const 2))
  (call $flush)))
