// voxnote-llm: study AI engine (ROADMAP §8.2). llama.cpp with the output constrained by a grammar
// built from the requested JSON Schema, so the model cannot answer outside the contract.
// Protocol: contracts/ipc (load_model, generate, cancel, unload).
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

#include "voxnote/cli.hpp"

#if defined(VOXNOTE_WITH_LLAMA)
#include "hardware.hpp"
#include "json-schema-to-grammar.h"
#include "llama.h"
#endif

namespace voxnote {
namespace {

#if defined(VOXNOTE_WITH_LLAMA)

std::vector<DeviceType> compiled_backends() {
  std::vector<DeviceType> backends{DeviceType::Cpu};
#if defined(VOXNOTE_VULKAN)
  backends.push_back(DeviceType::Vulkan);
#endif
  return backends;
}

#if defined(VOXNOTE_VULKAN)
/// Finds the ggml device of the GPU with this index (same order as detect_devices()).
ggml_backend_dev_t gpu_device(int index) {
  int gpu = 0;
  for (size_t i = 0; i < ggml_backend_dev_count(); ++i) {
    ggml_backend_dev_t dev = ggml_backend_dev_get(i);
    const auto type = ggml_backend_dev_type(dev);
    if (type != GGML_BACKEND_DEVICE_TYPE_GPU && type != GGML_BACKEND_DEVICE_TYPE_IGPU) continue;
    if (gpu++ == index) return dev;
  }
  return nullptr;
}
#endif

/// Fills the batch with tokens at consecutive positions; logits only for the last one if asked.
// Length of the longest prefix of `s` that does not end inside a UTF-8 character: a token can
// carry half of "ó", and the rest comes with the next one.
size_t complete_utf8(const std::string& s) {
  size_t end = s.size();
  size_t back = 0;
  while (back < 4 && back < end) {
    const unsigned char c = static_cast<unsigned char>(s[end - 1 - back]);
    if ((c & 0xC0) != 0x80) {  // a lead byte (or ASCII): does its character fit?
      const size_t need = c < 0x80 ? 1 : (c >> 5) == 0x6 ? 2 : (c >> 4) == 0xE ? 3 : 4;
      return back + 1 >= need ? end : end - 1 - back;
    }
    ++back;
  }
  return end;
}

void set_tokens(llama_batch_ext* batch, const llama_token* tokens, int n, llama_pos pos0,
                bool logits) {
  llama_batch_ext_clear(batch);
  for (int i = 0; i < n; ++i) {
    const int32_t idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
    const llama_pos pos = pos0 + i;
    llama_batch_ext_set_pos(batch, idx, &pos);
  }
  if (logits) llama_batch_ext_set_output_logits(batch, n - 1, true);
}

/// Owns a llama_batch_ext.
struct Batch {
  explicit Batch(llama_context* ctx) : ptr(llama_batch_ext_init(ctx)) {}
  ~Batch() { llama_batch_ext_free(ptr); }
  Batch(const Batch&) = delete;
  Batch& operator=(const Batch&) = delete;
  llama_batch_ext* ptr;
};

constexpr int kDefaultContext = 8192;
constexpr int kDefaultMaxTokens = 2048;

class LlmEngine {
 public:
  LlmEngine() {
    llama_log_set(&LlmEngine::log, nullptr);
    llama_backend_init();
  }

  ~LlmEngine() {
    stop_worker();
    unload_model();
    llama_backend_free();
  }

  LlmEngine(const LlmEngine&) = delete;
  LlmEngine& operator=(const LlmEngine&) = delete;

  std::map<std::string, Handler> handlers() {
    auto h = base_handlers("llm", compiled_backends(), [] { return detect_devices(); });
    h["load_model"] = [this](const Command& c, const Emit& emit) { return load_model(c, emit); };
    h["generate"] = [this](const Command& c, const Emit& emit) { return generate(c, emit); };
    h["cancel"] = [this](const Command& c, const Emit& emit) { return cancel(c, emit); };
    h["unload"] = [this](const Command& c, const Emit& emit) {
      if (busy_) {
        emit(make_error(c.id, ErrorCode::Internal, "Hay una generación en curso", true));
        return true;
      }
      stop_worker();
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
      emit(make_error(c.id, ErrorCode::Internal, "Hay una generación en curso", true));
      return true;
    }
    const std::string path = c.body.value("model_path", "");
    const std::string device = c.body.value("device", "CPU");
    json opts = c.body.value("options", json::object());
    if (!opts.is_object()) opts = json::object();
    if (!std::filesystem::is_regular_file(path)) {
      emit(make_error(c.id, ErrorCode::ModelNotFound, "No existe el modelo " + path, false));
      return true;
    }

    llama_model_params mp = llama_model_default_params();
    std::string device_name = cpu_name();
    bool gpu = false;
#if defined(VOXNOTE_VULKAN)
    ggml_backend_dev_t devices[2] = {nullptr, nullptr};
#endif
    if (device == "VULKAN") {
#if defined(VOXNOTE_VULKAN)
      ggml_backend_dev_t dev = gpu_device(opts.value("gpu_index", 0));
      if (dev == nullptr) {
        emit(make_error(c.id, ErrorCode::DeviceUnavailable,
                        "No se encontró una tarjeta gráfica compatible con Vulkan", true));
        return true;
      }
      devices[0] = dev;
      mp.devices = devices;
      mp.n_gpu_layers = 999;  // the whole model on the GPU
      const char* desc = ggml_backend_dev_description(dev);
      device_name = desc != nullptr && *desc ? desc : ggml_backend_dev_name(dev);
      gpu = true;
#else
      emit(make_error(c.id, ErrorCode::DeviceUnavailable,
                      "Este voxnote-llm no se compiló con Vulkan", true));
      return true;
#endif
    } else if (device == "NPU") {
      emit(make_error(c.id, ErrorCode::DeviceUnavailable,
                      "El resumen no corre en la NPU; usa la gráfica o el procesador", true));
      return true;
    } else {
      mp.n_gpu_layers = 0;
    }

    stop_worker();
    unload_model();
    const auto start = std::chrono::steady_clock::now();
    model_ = llama_model_load_from_file(path.c_str(), mp);
    if (model_ == nullptr) {
      emit(make_error(c.id, gpu ? ErrorCode::DeviceUnavailable : ErrorCode::Internal,
                      gpu ? "La tarjeta gráfica no pudo cargar el modelo"
                          : "llama.cpp no pudo cargar " + path,
                      gpu));
      return true;
    }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = static_cast<uint32_t>(opts.value("context_tokens", kDefaultContext));
    cp.n_batch = 512;
    const int threads = opts.value("threads", recommended_threads(detect_cores()));
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.offload_kqv = gpu;
    cp.no_perf = true;
    ctx_ = llama_init_from_model(model_, cp);
    if (ctx_ == nullptr) {
      unload_model();
      emit(make_error(c.id, ErrorCode::OutOfMemory,
                      "No hay memoria para un contexto de " + std::to_string(cp.n_ctx) +
                          " tokens",
                      true));
      return true;
    }
    json e = make_event(c.id, "model_loaded");
    e["device"] = device;
    e["device_name"] = device_name;
    e["ms"] = std::chrono::duration_cast<std::chrono::milliseconds>(
                  std::chrono::steady_clock::now() - start)
                  .count();
    emit(e);
    return true;
  }

  bool generate(const Command& c, const Emit& emit) {
    if (ctx_ == nullptr) {
      emit(make_error(c.id, ErrorCode::ModelNotFound, "Primero carga un modelo (load_model)", false));
      return true;
    }
    if (busy_) {
      emit(make_error(c.id, ErrorCode::Internal, "Ya hay una generación en curso", true));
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
      json final_event;
      try {
        final_event = run_generation(body, out);
      } catch (const std::exception& e) {
        final_event = make_error(body.at("id").get<std::string>(), ErrorCode::Internal,
                                 std::string("Error al generar: ") + e.what(), true);
      }
      busy_ = false;  // free before answering, so the next command is accepted right away
      out(final_event);
    });
    return true;
  }

  /// The prompt as one user turn of the model's chat template.
  std::string chat_prompt(const std::string& prompt) const {
    const char* tmpl = llama_model_chat_template(model_, nullptr);
    if (tmpl == nullptr) return prompt;
    llama_chat_message msg{"user", prompt.c_str()};
    std::vector<char> buf(prompt.size() * 2 + 512);
    int n = llama_chat_apply_template(tmpl, &msg, 1, true, buf.data(),
                                      static_cast<int32_t>(buf.size()));
    if (n > static_cast<int>(buf.size())) {
      buf.resize(static_cast<size_t>(n));
      n = llama_chat_apply_template(tmpl, &msg, 1, true, buf.data(),
                                    static_cast<int32_t>(buf.size()));
    }
    return n < 0 ? prompt : std::string(buf.data(), static_cast<size_t>(n));
  }

  // Streams progress while it reads the prompt and a token event per generated piece, so the app
  // can show that work is going on (long prompts take minutes on a CPU).
  json run_generation(const json& body, const Emit& emit) {
    const std::string id = body.at("id").get<std::string>();
    const llama_vocab* vocab = llama_model_get_vocab(model_);
    const int max_tokens = body.value("max_tokens", kDefaultMaxTokens);
    const float temperature = body.value("temperature", 0.2f);

    std::string grammar;
    try {
      grammar = json_schema_to_grammar(common_json::parse(body.at("json_schema").dump()));
    } catch (const std::exception& e) {
      return make_error(id, ErrorCode::Internal,
                        std::string("No se pudo convertir el esquema en gramática: ") + e.what(),
                        false);
    }

    const std::string text = chat_prompt(body.value("prompt", ""));
    std::vector<llama_token> tokens(text.size() + 16);
    int n_prompt = llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()),
                                  tokens.data(), static_cast<int32_t>(tokens.size()), true, true);
    if (n_prompt < 0) {
      tokens.resize(static_cast<size_t>(-n_prompt));
      n_prompt = llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()),
                                tokens.data(), static_cast<int32_t>(tokens.size()), true, true);
    }
    tokens.resize(static_cast<size_t>(std::max(n_prompt, 0)));
    const int n_ctx = static_cast<int>(llama_n_ctx(ctx_));
    if (n_prompt + max_tokens > n_ctx) {
      return make_error(id, ErrorCode::OutOfMemory,
                        "El texto no cabe en el contexto: " + std::to_string(n_prompt) +
                            " tokens de entrada + " + std::to_string(max_tokens) +
                            " de salida > " + std::to_string(n_ctx),
                        false);
    }

    llama_memory_clear(llama_get_memory(ctx_), true);
    const auto start = std::chrono::steady_clock::now();
    const int n_batch = static_cast<int>(llama_n_batch(ctx_));
    Batch batch(ctx_);
    for (int i = 0; i < n_prompt; i += n_batch) {
      if (cancel_) return canceled(id);
      const int n = std::min(n_batch, n_prompt - i);
      set_tokens(batch.ptr, tokens.data() + i, n, i, i + n == n_prompt);
      if (llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch.ptr) != 0) {
        return make_error(id, ErrorCode::Internal, "llama.cpp falló al leer la entrada", true);
      }
      json progress = make_event(id, "progress");
      progress["ratio"] = static_cast<double>(i + n) / n_prompt;
      emit(progress);
    }
    llama_pos pos = n_prompt;

    llama_sampler* chain = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(chain, llama_sampler_init_grammar(vocab, grammar.c_str(), "root"));
    if (temperature <= 0.0f) {
      llama_sampler_chain_add(chain, llama_sampler_init_greedy());
    } else {
      llama_sampler_chain_add(chain, llama_sampler_init_top_k(40));
      llama_sampler_chain_add(chain, llama_sampler_init_top_p(0.95f, 1));
      llama_sampler_chain_add(chain, llama_sampler_init_temp(temperature));
      llama_sampler_chain_add(chain, llama_sampler_init_dist(42));
    }

    std::string output;
    std::string unsent;  // generated bytes not yet sent as a token event
    int generated = 0;
    bool finished = false;
    char piece[256];
    while (generated < max_tokens) {
      if (cancel_) {
        llama_sampler_free(chain);
        return canceled(id);
      }
      llama_token token = llama_sampler_sample(chain, ctx_, -1);
      if (llama_vocab_is_eog(vocab, token)) {
        finished = true;
        break;
      }
      const int n = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
      if (n > 0) {
        output.append(piece, static_cast<size_t>(n));
        unsent.append(piece, static_cast<size_t>(n));
        const size_t ready = complete_utf8(unsent);
        if (ready > 0) {
          json tok = make_event(id, "token");
          tok["text"] = unsent.substr(0, ready);
          emit(tok);
          unsent.erase(0, ready);
        }
      }
      ++generated;
      set_tokens(batch.ptr, &token, 1, pos++, true);
      if (llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch.ptr) != 0) {
        llama_sampler_free(chain);
        return make_error(id, ErrorCode::Internal, "llama.cpp falló al generar", true);
      }
    }
    llama_sampler_free(chain);
    const auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                        std::chrono::steady_clock::now() - start)
                        .count();
    if (!finished) {
      return make_error(id, ErrorCode::Internal,
                        "La respuesta se cortó en " + std::to_string(max_tokens) + " tokens",
                        true);
    }
    json parsed;
    try {
      parsed = json::parse(output);
    } catch (const std::exception&) {
      return make_error(id, ErrorCode::Internal, "El modelo no devolvió JSON válido", true);
    }
    json done = make_event(id, "done");
    done["json"] = parsed;
    done["tokens"] = generated;
    done["prompt_tokens"] = n_prompt;
    done["ms"] = ms;
    return done;
  }

  static json canceled(const std::string& id) {
    json e = make_event(id, "canceled");
    e["target_id"] = id;
    return e;
  }

  bool cancel(const Command& c, const Emit& emit) {
    const std::string target = c.body.value("target_id", "");
    std::string running;
    {
      std::lock_guard<std::mutex> lock(mutex_);
      running = job_id_;
    }
    if (busy_ && target == running) {
      cancel_ = true;  // the worker answers "canceled"
    } else {
      emit(canceled(target));  // nothing running: cancel is idempotent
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
      llama_free(ctx_);
      ctx_ = nullptr;
    }
    if (model_ != nullptr) {
      llama_model_free(model_);
      model_ = nullptr;
    }
  }

  llama_model* model_ = nullptr;
  llama_context* ctx_ = nullptr;
  std::thread worker_;
  std::atomic<bool> busy_{false};
  std::atomic<bool> cancel_{false};
  std::mutex mutex_;
  std::string job_id_;
};

#endif  // VOXNOTE_WITH_LLAMA

}  // namespace
}  // namespace voxnote

int main(int argc, char** argv) {
  using namespace voxnote;
#if defined(VOXNOTE_WITH_LLAMA)
  LlmEngine engine;  // destroyed after the loop: cancels and joins the worker
  return engine_main(argc, argv, "voxnote-llm", "VoxNote study AI engine", engine.handlers());
#else
  // Built without llama.cpp (the ASR tree): protocol only, generation is unavailable.
  auto probe = [] {
    return std::vector<DeviceInfo>{{DeviceType::Cpu, cpu_name(), std::nullopt, std::nullopt}};
  };
  return engine_main(argc, argv, "voxnote-llm", "VoxNote study AI engine",
                     base_handlers("llm", {DeviceType::Cpu}, probe));
#endif
}
