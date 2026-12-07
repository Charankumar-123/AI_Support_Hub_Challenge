/**
 * Dedicated Web Audio Rendering-Thread Processor for Live 16kHz PCM16 Capture.
 * Replaces deprecated ScriptProcessorNode to eliminate main-thread audio glitches.
 */
class Pcm16CaptureWorkletProcessor extends AudioWorkletProcessor {
  constructor() {
    super();
    this._buffer = [];
    this._targetChunkSize = 4096;
  }

  process(inputs) {
    const input = inputs && inputs[0];
    if (!input || !input[0]) {
      return true;
    }
    const channelData = input[0];
    for (let i = 0; i < channelData.length; i++) {
      this._buffer.push(channelData[i]);
    }
    if (this._buffer.length >= this._targetChunkSize) {
      const chunk = new Float32Array(this._buffer.splice(0, this._targetChunkSize));
      this.port.postMessage(chunk, [chunk.buffer]);
    }
    return true;
  }
}

registerProcessor('pcm16-capture-processor', Pcm16CaptureWorkletProcessor);
