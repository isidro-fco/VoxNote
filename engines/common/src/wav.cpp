#include "voxnote/wav.hpp"

#include <cstdint>
#include <cstring>
#include <fstream>

namespace voxnote {
namespace {

std::uint32_t u32(const unsigned char* p) {
  return p[0] | (p[1] << 8) | (p[2] << 16) | (static_cast<std::uint32_t>(p[3]) << 24);
}

std::uint16_t u16(const unsigned char* p) { return static_cast<std::uint16_t>(p[0] | (p[1] << 8)); }

}  // namespace

std::vector<float> read_wav_16k_mono(const std::string& path) {
  std::ifstream in(path, std::ios::binary);
  if (!in) {
    throw BadAudioError("No se puede abrir el audio: " + path);
  }
  unsigned char header[12];
  if (!in.read(reinterpret_cast<char*>(header), 12) || std::memcmp(header, "RIFF", 4) != 0 ||
      std::memcmp(header + 8, "WAVE", 4) != 0) {
    throw BadAudioError("No es un archivo WAV: " + path);
  }
  std::uint16_t format = 0, channels = 0, bits = 0;
  std::uint32_t rate = 0;
  bool have_fmt = false;
  unsigned char chunk[8];
  while (in.read(reinterpret_cast<char*>(chunk), 8)) {
    std::uint32_t size = u32(chunk + 4);
    if (std::memcmp(chunk, "fmt ", 4) == 0) {
      std::vector<unsigned char> fmt(size);
      if (size < 16 || !in.read(reinterpret_cast<char*>(fmt.data()), size)) {
        throw BadAudioError("Encabezado fmt inválido");
      }
      format = u16(fmt.data());
      channels = u16(fmt.data() + 2);
      rate = u32(fmt.data() + 4);
      bits = u16(fmt.data() + 14);
      if (format == 0xFFFE && size >= 26) {  // WAVE_FORMAT_EXTENSIBLE: real format in the GUID
        format = u16(fmt.data() + 24);
      }
      have_fmt = true;
    } else if (std::memcmp(chunk, "data", 4) == 0) {
      if (!have_fmt) {
        throw BadAudioError("Falta el encabezado fmt");
      }
      if (channels != 1 || rate != kSampleRate) {
        throw BadAudioError("Se espera WAV mono de 16 kHz, llegó " + std::to_string(channels) +
                            " canal(es) a " + std::to_string(rate) + " Hz");
      }
      std::vector<char> raw(size);
      in.read(raw.data(), size);
      raw.resize(static_cast<std::size_t>(in.gcount()));
      std::vector<float> samples;
      if (format == 1 && bits == 16) {
        samples.resize(raw.size() / 2);
        for (std::size_t i = 0; i < samples.size(); ++i) {
          std::int16_t v;
          std::memcpy(&v, raw.data() + 2 * i, 2);
          samples[i] = static_cast<float>(v) / 32768.0f;
        }
      } else if (format == 3 && bits == 32) {
        samples.resize(raw.size() / 4);
        std::memcpy(samples.data(), raw.data(), samples.size() * 4);
      } else {
        throw BadAudioError("Formato WAV no soportado (se espera PCM 16 bits o float 32 bits)");
      }
      return samples;
    } else {
      in.seekg(size + (size & 1), std::ios::cur);  // chunks are word-aligned
    }
  }
  throw BadAudioError("El WAV no tiene datos de audio");
}

}  // namespace voxnote
