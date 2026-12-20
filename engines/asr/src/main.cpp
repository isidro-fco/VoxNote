// voxnote-asr: speech-to-text engine (whisper.cpp; NPU via OpenVINO pending, ADR-016).
// ROADMAP §8.1. Protocol: contracts/ipc.
#include <algorithm>
#include <atomic>
#include <chrono>
#include <filesystem>
#include <iostream>
#include <map>
#include <mutex>
#include <optional>
#include <string>
#include <thread>
#include <vector>

#include "hardware.hpp"
#include "segment_normalizer.hpp"
#include "voxnote/cli.hpp"
#include "voxnote/wav.hpp"
#include "whisper.h"

namespace voxnote {
namespace {

std::vector<DeviceType> compiled_backends() {
  std::vector<DeviceType> backends{DeviceType::Cpu};
#if defined(VOXNOTE_VULKAN)
  backends.push_back(DeviceType::Vulkan);
#endif
  return backends;
}

int default_threads() { return recommended_threads(detect_cores()); }

/// State shared with whisper's callbacks during one transcription.
struct Run {
  std::string id;
  Emit emit;
  SegmentNormalizer normalizer;
  int next_idx = 0;
  int last_percent = -1;
  const std::atomic<bool>* cancel = nullptr;
  /// Live phrases: where the phrase starts in the recording, and whether it is a partial update.
  int64_t offset_ms = 0;
  std::optional<bool> partial;
  bool report_progress = true;

  void emit_segments(const std::vector<TimedText>& segments) {
    for (const TimedText& s : segments) {
      json e = make_event(id, "segment");
      e["idx"] = next_idx++;
      e["start_ms"] = s.start_ms + offset_ms;
      e["end_ms"] = s.end_ms + offset_ms;
      e["text"] = s.text;
      if (partial) e["partial"] = *partial;
      emit(e);
    }
  }
};

void on_new_segment(whisper_context* ctx, whisper_state*, int n_new, void* user) {
  auto* run = static_cast<Run*>(user);
  const int n = whisper_full_n_segments(ctx);
  for (int i = n - n_new; i < n; ++i) {
    // whisper times are in centiseconds.
    TimedText raw{whisper_full_get_segment_t0(ctx, i) * 10, whisper_full_get_segment_t1(ctx, i) * 10,
                  whisper_full_get_segment_text(ctx, i)};
    run->emit_segments(run->normalizer.push(std::move(raw)));
  }
}

void on_progress(whisper_context*, whisper_state*, int percent, void* user) {
  auto* run = static_cast<Run*>(user);
  if (run->report_progress && percent != run->last_percent && percent < 100) {
    run->last_percent = percent;
    json e = make_event(run->id, "progress");
    e["ratio"] = std::clamp(percent, 0, 100) / 100.0;
    run->emit(e);
  }
}

bool on_abort(void* user) { return static_cast<const std::atomic<bool>*>(user)->load(); }

class AsrEngine {
 public:
  AsrEngine() { whisper_log_set(&AsrEngine::log, nullptr); }

  ~AsrEngine() {
    stop_worker();
    unload_model();
  }

  AsrEngine(const AsrEngine&) = delete;
  AsrEngine& operator=(const AsrEngine&) = delete;

  std::map<std::string, Handler> handlers() {
    auto probe = [] { return detect_devices(); };
    auto h = base_handlers("asr", compiled_backends(), probe);
    h["load_model"] = [this](const Command& c, const Emit& emit) { return load_model(c, emit); };
    h["transcribe"] = [this](const Command& c, const Emit& emit) { return transcribe(c, emit); };
    h["live_chunk"] = [this](const Command& c, const Emit& emit) { return transcribe(c, emit); };
    h["cancel"] = [this](const Command& c, const Emit& emit) { return cancel(c, emit); };
    h["unload"] = [this](const Command& c, const Emit& emit) {
      if (busy_) {
        emit(make_error(c.id, ErrorCode::Internal, "Hay una transcripción en curso", true));
        return true;
      }
      unload_model();
      emit(make_event(c.id, "unloaded"));
      return true;
    };
    return h;
  }

 private:
  static void log(ggml_log_level level, const char* text, void*) {
    if (level >= GGML_LOG_LEVEL_WARN) std::cerr << text;
  }

  bool load_model(const Command& c, const Emit& emit) {
    if (busy_) {
      emit(make_error(c.id, ErrorCode::Internal, "Hay una transcripción en curso", true));
      return true;
    }
    const std::string path = c.body.value("model_path", "");
    const std::string device = c.body.value("device", "CPU");
    if (!std::filesystem::is_regular_file(path)) {
      emit(make_error(c.id, ErrorCode::ModelNotFound, "No existe el modelo " + path, false));
      return true;
    }
    whisper_context_params params = whisper_context_default_params();
    params.use_gpu = false;
    std::string device_name = cpu_name();
    json opts = c.body.value("options", json::object());
    if (!opts.is_object()) opts = json::object();
    if (device == "VULKAN") {
#if defined(VOXNOTE_VULKAN)
      const int index = opts.value("gpu_index", 0);
      std::optional<DeviceInfo> gpu;
      for (const DeviceInfo& d : detect_devices()) {
        if (d.type == DeviceType::Vulkan && d.index == index) gpu = d;
      }
      if (!gpu) {
        emit(make_error(c.id, ErrorCode::DeviceUnavailable,
                        "No se encontró una tarjeta gráfica compatible con Vulkan", true));
        return true;
      }
      params.use_gpu = true;
      params.gpu_device = index;
      device_name = gpu->name;
#else
      emit(make_error(c.id, ErrorCode::DeviceUnavailable,
                      "Este voxnote-asr no se compiló con Vulkan", true));
      return true;
#endif
    } else if (device == "NPU") {
      emit(make_error(c.id, ErrorCode::DeviceUnavailable,
                      "Esta versión de voxnote-asr no incluye la NPU (OpenVINO)", true));
      return true;
    }
    threads_ = opts.value("threads", default_threads());
    unload_model();
    const auto start = std::chrono::steady_clock::now();
    ctx_ = whisper_init_from_file_with_params(path.c_str(), params);
    if (ctx_ == nullptr) {
      // On a GPU this is usually missing memory or a driver problem: let Java fall back.
      if (params.use_gpu) {
        emit(make_error(c.id, ErrorCode::DeviceUnavailable,
                        "La tarjeta gráfica no pudo cargar el modelo", true));
      } else {
        emit(make_error(c.id, ErrorCode::Internal, "whisper.cpp no pudo cargar " + path, false));
      }
      return true;
    }
    device_ = device;
    json e = make_event(c.id, "model_loaded");
    e["device"] = device;
    e["device_name"] = device_name;
    e["ms"] = std::chrono::duration_cast<std::chrono::milliseconds>(
                  std::chrono::steady_clock::now() - start)
                  .count();
    emit(e);
    return true;
  }

  bool transcribe(const Command& c, const Emit& emit) {
    if (ctx_ == nullptr) {
      emit(make_error(c.id, ErrorCode::ModelNotFound, "Primero carga un modelo (load_model)", false));
      return true;
    }
    if (busy_) {
      emit(make_error(c.id, ErrorCode::Internal, "Ya hay una transcripción en curso", true));
      return true;
    }
    stop_worker();  // joins the previous, finished worker
    busy_ = true;
    cancel_ = false;
    {
      std::lock_guard<std::mutex> lock(mutex_);
      job_id_ = c.id;
    }
    json body = c.body;
    Emit out = emit;
    worker_ = std::thread([this, body = std::move(body), out = std::move(out)]() {
      json final_event = run_transcription(body, out);
      busy_ = false;  // free before answering, so the next command is accepted right away
      out(final_event);
    });
    return true;
  }

  /// Runs whisper, emitting progress and segments. Returns the final event (done, canceled, error).
  /// A live_chunk is a short phrase cut by the app's VAD (ROADMAP §9.4): no VAD, no beam search,
  /// no context from earlier phrases, and times shifted by offset_ms.
  json run_transcription(const json& body, const Emit& emit) {
    const std::string id = body.at("id").get<std::string>();
    const bool live = body.value("cmd", "") == "live_chunk";
    std::vector<float> samples;
    try {
      samples = read_wav_16k_mono(body.value("wav_path", ""));
    } catch (const BadAudioError& e) {
      return make_error(id, ErrorCode::BadAudio, e.what(), false);
    }
    std::string language = "auto";
    if (auto it = body.find("language"); it != body.end() && it->is_string()) {
      language = it->get<std::string>();
    }
    const int beam = live ? 1 : body.value("beam_size", 5);
    const std::string vad_model = live ? "" : body.value("vad_model_path", "");

    whisper_full_params p = whisper_full_default_params(beam > 1 ? WHISPER_SAMPLING_BEAM_SEARCH
                                                                 : WHISPER_SAMPLING_GREEDY);
    p.n_threads = threads_;
    p.language = language.c_str();
    p.translate = false;
    p.print_progress = false;
    p.print_realtime = false;
    p.print_special = false;
    p.print_timestamps = false;
    p.beam_search.beam_size = beam;
    if (live) {
      p.no_context = true;  // each phrase stands alone: no hallucinated carry-over
      // Whisper encodes 30 s windows (1500 frames, 50 per second). A phrase of a few seconds only
      // needs its own length plus margin: several times faster, which keeps the live delay low.
      const int frames = static_cast<int>(samples.size() * 50 / kSampleRate) + 64;
      p.audio_ctx = std::clamp(frames, 256, 1500);
    } else if (body.value("vad", true) && std::filesystem::is_regular_file(vad_model)) {
      p.vad = true;
      p.vad_model_path = vad_model.c_str();
    } else if (body.value("vad", true)) {
      std::cerr << "voxnote-asr: VAD requested without vad_model_path; transcribing everything\n";
    }

    Run run{id, emit, SegmentNormalizer{}, 0, -1, &cancel_, 0, std::nullopt, true};
    if (live) {
      run.offset_ms = body.value("offset_ms", int64_t{0});
      run.partial = !body.value("final", true);
      run.report_progress = false;
    }
    p.new_segment_callback = on_new_segment;
    p.new_segment_callback_user_data = &run;
    p.progress_callback = on_progress;
    p.progress_callback_user_data = &run;
    p.abort_callback = on_abort;
    p.abort_callback_user_data = &cancel_;

    const auto start = std::chrono::steady_clock::now();
    const int rc = whisper_full(ctx_, p, samples.data(), static_cast<int>(samples.size()));
    const double seconds =
        std::chrono::duration<double>(std::chrono::steady_clock::now() - start).count();

    // Whatever was transcribed is kept, also when canceled (ROADMAP §9.2).
    run.emit_segments(run.normalizer.flush());
    if (cancel_) {
      json e = make_event(id, "canceled");
      e["target_id"] = id;
      return e;
    }
    if (rc != 0) {
      return make_error(id, ErrorCode::Internal,
                        "whisper_full falló con código " + std::to_string(rc), true);
    }
    if (live) {
      json done = make_event(id, "done");
      done["segments"] = run.next_idx;
      done["ms"] = static_cast<int64_t>(seconds * 1000);
      return done;
    }
    json progress = make_event(id, "progress");
    progress["ratio"] = 1.0;
    emit(progress);
    json done = make_event(id, "done");
    done["segments"] = run.next_idx;
    done["detected_language"] = whisper_lang_str(whisper_full_lang_id(ctx_));
    const double audio_seconds = static_cast<double>(samples.size()) / kSampleRate;
    done["rtf"] = audio_seconds > 0 ? seconds / audio_seconds : 0.0;
    return done;
  }

  bool cancel(const Command& c, const Emit& emit) {
    const std::string target = c.body.value("target_id", "");
    std::string running;
    {
      std::lock_guard<std::mutex> lock(mutex_);
      running = job_id_;
    }
    if (busy_ && target == running) {
      cancel_ = true;  // the worker answers "canceled" when whisper stops
    } else {
      json e = make_event(target, "canceled");  // nothing running: cancel is idempotent
      e["target_id"] = target;
      emit(e);
    }
    return true;
  }

  void stop_worker() {
    if (worker_.joinable()) {
      cancel_ = true;
      worker_.join();
    }
  }

  void unload_model() {
    if (ctx_ != nullptr) {
      whisper_free(ctx_);
      ctx_ = nullptr;
    }
  }

  whisper_context* ctx_ = nullptr;
  std::string device_;
  int threads_ = 4;
  std::thread worker_;
  std::atomic<bool> busy_{false};
  std::atomic<bool> cancel_{false};
  std::mutex mutex_;
  std::string job_id_;
};

}  // namespace
}  // namespace voxnote

int main(int argc, char** argv) {
  voxnote::AsrEngine engine;  // destroyed after the loop: cancels and joins the worker
  return voxnote::engine_main(argc, argv, "voxnote-asr", "VoxNote speech-to-text engine",
                              engine.handlers());
}
