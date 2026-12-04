import { RecordingPresets, requestRecordingPermissionsAsync, setAudioModeAsync, useAudioRecorder } from 'expo-audio';
import { File } from 'expo-file-system';
import { useEffect, useRef, useState } from 'react';

const MAX_SECONDS = 180;

/**
 * Records a short voice note. The audio file is deleted as soon as it has been handed to the caller,
 * so nothing is kept on the device after transcription.
 */
export function useVoiceCapture(onRecorded: (uri: string) => Promise<void>) {
  const recorder = useAudioRecorder(RecordingPresets.HIGH_QUALITY);
  const [recording, setRecording] = useState(false);
  const [seconds, setSeconds] = useState(0);
  const [denied, setDenied] = useState(false);
  const timer = useRef<ReturnType<typeof setInterval> | null>(null);

  useEffect(() => () => {
    if (timer.current) {
      clearInterval(timer.current);
    }
  }, []);

  async function start() {
    const perm = await requestRecordingPermissionsAsync();
    if (!perm.granted) {
      setDenied(true);
      return;
    }
    setDenied(false);
    await setAudioModeAsync({ allowsRecording: true, playsInSilentMode: true });
    await recorder.prepareToRecordAsync();
    recorder.record();
    setSeconds(0);
    setRecording(true);
    timer.current = setInterval(() => {
      setSeconds((s) => {
        if (s + 1 >= MAX_SECONDS) {
          void stop();
        }
        return s + 1;
      });
    }, 1000);
  }

  async function stop() {
    if (timer.current) {
      clearInterval(timer.current);
      timer.current = null;
    }
    if (!recording && !recorder.isRecording) {
      return;
    }
    await recorder.stop();
    setRecording(false);
    await setAudioModeAsync({ allowsRecording: false });
    const uri = recorder.uri;
    if (!uri) {
      return;
    }
    try {
      await onRecorded(uri);
    } finally {
      try {
        new File(uri).delete();
      } catch {
        // Temporary file may already be gone.
      }
    }
  }

  return { start, stop, recording, seconds, denied };
}
