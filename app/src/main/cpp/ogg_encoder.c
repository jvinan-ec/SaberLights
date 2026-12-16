#include "ogg_encoder.h"

#include <stdlib.h>
#include <string.h>
#include <vorbis/vorbisenc.h>

struct SlEncoder {
    ogg_stream_state os;
    vorbis_info vi;
    vorbis_comment vc;
    vorbis_dsp_state vd;
    vorbis_block vb;
    int channels;
    int finished;
    int eos;
    unsigned char* buf;
    size_t len;
    size_t cap;
};

static int append(SlEncoder* e, const unsigned char* data, long n) {
    if (n <= 0) return 0;
    if (e->len + (size_t)n > e->cap) {
        size_t nc = e->cap ? e->cap : 65536;
        while (nc < e->len + (size_t)n) nc *= 2;
        unsigned char* nb = (unsigned char*)realloc(e->buf, nc);
        if (!nb) return -1;
        e->buf = nb;
        e->cap = nc;
    }
    memcpy(e->buf + e->len, data, (size_t)n);
    e->len += (size_t)n;
    return 0;
}

static int write_page(SlEncoder* e, ogg_page* og) {
    if (append(e, og->header, og->header_len)) return -1;
    return append(e, og->body, og->body_len);
}

/* Saca todos los bloques listos, los codifica y vuelca las páginas Ogg completas. */
static int drain(SlEncoder* e) {
    ogg_packet op;
    ogg_page og;
    while (vorbis_analysis_blockout(&e->vd, &e->vb) == 1) {
        vorbis_analysis(&e->vb, NULL);
        vorbis_bitrate_addblock(&e->vb);
        while (vorbis_bitrate_flushpacket(&e->vd, &op)) {
            ogg_stream_packetin(&e->os, &op);
            while (!e->eos) {
                if (ogg_stream_pageout(&e->os, &og) == 0) break;
                if (write_page(e, &og)) return -1;
                if (ogg_page_eos(&og)) e->eos = 1;
            }
        }
    }
    return 0;
}

SlEncoder* sl_encoder_create(int channels, int sample_rate, float quality) {
    if (channels < 1 || channels > 2 || sample_rate < 8000) return NULL;
    SlEncoder* e = (SlEncoder*)calloc(1, sizeof(SlEncoder));
    if (!e) return NULL;
    e->channels = channels;

    vorbis_info_init(&e->vi);
    if (vorbis_encode_init_vbr(&e->vi, channels, sample_rate, quality) != 0) {
        vorbis_info_clear(&e->vi);
        free(e);
        return NULL;
    }
    vorbis_comment_init(&e->vc);
    vorbis_comment_add_tag(&e->vc, "ENCODER", "SaberLights");
    vorbis_analysis_init(&e->vd, &e->vi);
    vorbis_block_init(&e->vd, &e->vb);
    ogg_stream_init(&e->os, 0x5ABE1);

    ogg_packet header, header_comm, header_code;
    vorbis_analysis_headerout(&e->vd, &e->vc, &header, &header_comm, &header_code);
    ogg_stream_packetin(&e->os, &header);
    ogg_stream_packetin(&e->os, &header_comm);
    ogg_stream_packetin(&e->os, &header_code);

    /* Las cabeceras deben ir en sus propias páginas, antes del audio */
    ogg_page og;
    while (ogg_stream_flush(&e->os, &og) != 0) {
        if (write_page(e, &og)) { sl_encoder_destroy(e); return NULL; }
    }
    return e;
}

int sl_encoder_write(SlEncoder* e, const short* pcm, int frames) {
    if (!e || e->finished || frames < 0) return -1;
    if (frames == 0) return 0;
    float** buffer = vorbis_analysis_buffer(&e->vd, frames);
    if (e->channels == 2) {
        for (int i = 0; i < frames; i++) {
            buffer[0][i] = pcm[2 * i] / 32768.f;
            buffer[1][i] = pcm[2 * i + 1] / 32768.f;
        }
    } else {
        for (int i = 0; i < frames; i++) buffer[0][i] = pcm[i] / 32768.f;
    }
    vorbis_analysis_wrote(&e->vd, frames);
    return drain(e);
}

int sl_encoder_finish(SlEncoder* e) {
    if (!e || e->finished) return -1;
    e->finished = 1;
    vorbis_analysis_wrote(&e->vd, 0); /* fin del flujo */
    int r = drain(e);
    /* Por si quedara algo sin volcar */
    ogg_page og;
    while (!e->eos && ogg_stream_flush(&e->os, &og) != 0) {
        if (write_page(e, &og)) return -1;
        if (ogg_page_eos(&og)) e->eos = 1;
    }
    return r;
}

const unsigned char* sl_encoder_data(SlEncoder* e, size_t* len) {
    *len = e ? e->len : 0;
    return e ? e->buf : NULL;
}

void sl_encoder_take_reset(SlEncoder* e) {
    if (e) e->len = 0;
}

void sl_encoder_destroy(SlEncoder* e) {
    if (!e) return;
    ogg_stream_clear(&e->os);
    vorbis_block_clear(&e->vb);
    vorbis_dsp_clear(&e->vd);
    vorbis_comment_clear(&e->vc);
    vorbis_info_clear(&e->vi);
    free(e->buf);
    free(e);
}
