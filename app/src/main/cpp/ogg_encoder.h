/* Codificador Ogg Vorbis sencillo: PCM 16 bits entrelazado -> bytes de un archivo .ogg */
#ifndef SL_OGG_ENCODER_H
#define SL_OGG_ENCODER_H

#include <stddef.h>

typedef struct SlEncoder SlEncoder;

/* quality: de -0.1 a 1.0 (0.5 ~ 160 kbps). Devuelve NULL si la configuración no es válida. */
SlEncoder* sl_encoder_create(int channels, int sample_rate, float quality);

/* Codifica `frames` muestras por canal. Devuelve 0 si va bien. */
int sl_encoder_write(SlEncoder* e, const short* pcm, int frames);

/* Cierra el flujo (no se puede escribir más). */
int sl_encoder_finish(SlEncoder* e);

/* Bytes .ogg producidos desde la última llamada a sl_encoder_take_reset. */
const unsigned char* sl_encoder_data(SlEncoder* e, size_t* len);
void sl_encoder_take_reset(SlEncoder* e);

void sl_encoder_destroy(SlEncoder* e);

#endif
