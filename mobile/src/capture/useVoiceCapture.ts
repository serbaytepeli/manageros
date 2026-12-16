import { RecordingPresets, requestRecordingPermissionsAsync, setAudioModeAsync, useAudioRecorder } from 'expo-audio';
import { File } from 'expo-file-system';
import { useEffect, useRef, useState } from 'react';

const MAX_SECONDS = 120;

export type VoiceState = 'idle' | 'recording' | 'processing';

function deleteFile(uri: string | null | undefined) {
  if (!uri) {
    return;
  }
  try {
    new File(uri).delete();
  } catch {
    // Temporary file may already be gone.
  }
}

/**
 * Records a short voice note with the microphone (expo-audio, available in Expo Go). The microphone
 * permission is requested only when recording starts. The audio file is deleted as soon as it has been handed
 * to the caller, or immediately when the recording is cancelled, so no audio is kept on the device.
 */
export function useVoiceCapture(onRecorded: (uri: string) => Promise<void>) {
  const recorder = useAudioRecorder(RecordingPresets.HIGH_QUALITY);
  const [state, setState] = useState<VoiceState>('idle');
  const [seconds, setSeconds] = useState(0);
  const [denied, setDenied] = useState(false);
  const [failed, setFailed] = useState(false);
  const timer = useRef<ReturnType<typeof setInterval> | null>(null);
  const active = useRef(false);
  const finish = useRef<(keep: boolean) => Promise<void>>(async () => undefined);

  const clearTimer = () => {
    if (timer.current) {
      clearInterval(timer.current);
      timer.current = null;
    }
  };

  async function end(keep: boolean) {
    clearTimer();
    if (!active.current) {
      return;
    }
    active.current = false;
    let uri: string | null = null;
    try {
      await recorder.stop();
      uri = recorder.uri;
    } catch {
      setFailed(true);
    }
    try {
      await setAudioModeAsync({ allowsRecording: false });
    } catch {
      // Audio mode reset is best-effort.
    }
    if (!keep || !uri) {
      deleteFile(uri);
      setState('idle');
      return;
    }
    setState('processing');
    try {
      await onRecorded(uri);
    } finally {
      deleteFile(uri);
      setState('idle');
    }
  }
  useEffect(() => {
    finish.current = end;
  });

  useEffect(() => () => {
    clearTimer();
    if (active.current) {
      void finish.current(false);
    }
  }, []);

  async function start() {
    if (active.current || state === 'processing') {
      return;
    }
    setFailed(false);
    const perm = await requestRecordingPermissionsAsync();
    if (!perm.granted) {
      setDenied(true);
      return;
    }
    setDenied(false);
    try {
      await setAudioModeAsync({ allowsRecording: true, playsInSilentMode: true });
      await recorder.prepareToRecordAsync();
      recorder.record();
    } catch {
      setFailed(true);
      return;
    }
    active.current = true;
    setSeconds(0);
    setState('recording');
    timer.current = setInterval(() => {
      setSeconds((s) => {
        if (s + 1 >= MAX_SECONDS) {
          void finish.current(true);
        }
        return s + 1;
      });
    }, 1000);
  }

  return {
    start,
    /** Stops recording and hands the audio to the caller for transcription. */
    stop: () => end(true),
    /** Stops recording and discards the audio without sending it anywhere. */
    cancel: () => end(false),
    state,
    recording: state === 'recording',
    seconds,
    denied,
    failed,
    maxSeconds: MAX_SECONDS,
  };
}
