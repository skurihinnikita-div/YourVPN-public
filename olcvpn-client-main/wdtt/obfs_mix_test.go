package wdtt

import (
	"bytes"
	"encoding/binary"
	"testing"
	"time"
)

// MIX («unified»): после согласования расширения сессия раздаёт пакеты двумя
// потоками (голос SSRC=cfg.SSRC и видео SSRC=obfsPartnerSSRC), а каждый пакет
// всё ещё расшифровывается на приёмнике.
func TestObfsUnifiedDualStreamRoundTrip(t *testing.T) {
	key, err := deriveWrapKey("mix-test-password")
	if err != nil {
		t.Fatal(err)
	}
	cfg, err := NewObfsConfig("unified")
	if err != nil {
		t.Fatal(err)
	}
	if !cfg.Unified {
		t.Fatal("unified flag not set")
	}
	st, err := NewObfsState()
	if err != nil {
		t.Fatal(err)
	}
	st.OfferExtension()
	if st.EnableDual(key, cfg.SSRC) {
		t.Fatal("dual must not enable before the extension")
	}
	st.EnableExtension()
	if !st.EnableDual(key, cfg.SSRC) {
		t.Fatal("dual not enabled after extension")
	}
	partner := obfsPartnerSSRC(key, cfg.SSRC)
	if partner == cfg.SSRC {
		t.Fatal("partner SSRC equals the primary one")
	}

	plain := make([]byte, 2048)
	audio, video := 0, 0
	for i := 0; i < 4000; i++ {
		size := 1 + (i*7919)%1280
		payload := bytes.Repeat([]byte{byte(i)}, size)
		wire, err := obfsWrapPacket(key, payload, cfg, st)
		if err != nil {
			t.Fatal(err)
		}
		if wire[0]&0x10 == 0 {
			t.Fatalf("packet %d lacks the extension bit", i)
		}
		ssrc := binary.BigEndian.Uint32(wire[8:12])
		switch pt := wire[1] & 0x7f; pt {
		case obfsVideoPT:
			video++
			if ssrc != partner {
				t.Fatalf("video packet %d: ssrc %08x != partner %08x", i, ssrc, partner)
			}
		default:
			audio++
			if pt != obfsAudioPT || ssrc != cfg.SSRC {
				t.Fatalf("audio packet %d: pt %d ssrc %08x", i, pt, ssrc)
			}
		}
		m, err := obfsUnwrapPacket(key, wire, plain)
		if err != nil || !bytes.Equal(plain[:m], payload) {
			t.Fatalf("packet %d: unwrap %v", i, err)
		}
	}
	if audio == 0 || video == 0 {
		t.Fatalf("audio=%d video=%d — MIX did not split the streams", audio, video)
	}
}

// Без OfferExtension клиент остаётся на голом 12-байтовом заголовке (обратная
// совместимость со старыми серверами), и раунд-трип не ломается.
func TestObfsLegacyStaysBare(t *testing.T) {
	key, err := deriveWrapKey("legacy-password")
	if err != nil {
		t.Fatal(err)
	}
	cfg, err := NewObfsConfig("audio")
	if err != nil {
		t.Fatal(err)
	}
	st, err := NewObfsState()
	if err != nil {
		t.Fatal(err)
	}
	plain := make([]byte, 2048)
	for _, size := range []int{1, 100, 999, 1000, 1300} {
		payload := bytes.Repeat([]byte{0x5a}, size)
		wire, err := obfsWrapPacket(key, payload, cfg, st)
		if err != nil {
			t.Fatal(err)
		}
		if wire[0]&0x10 != 0 {
			t.Fatalf("size %d: legacy packet carries the extension bit", size)
		}
		m, err := obfsUnwrapPacket(key, wire, plain)
		if err != nil || !bytes.Equal(plain[:m], payload) {
			t.Fatalf("size %d: unwrap %v", size, err)
		}
	}
}

// Кэш VK Teams на диске: запись → чтение → удаление.
func TestTeamsStoreRoundTrip(t *testing.T) {
	dir := t.TempDir()
	setTeamsCacheFile(dir + "/teams_creds.json")

	creds := TurnCredentials{
		Username:    "1234567:user",
		Password:    "pass",
		ServerAddrs: []string{"1.2.3.4:3478"},
		ExpiresAt:   time.Now().Add(8 * time.Hour),
	}
	saveTeamsStored(0, creds)

	got, ok := loadTeamsStored(0, time.Now())
	if !ok || got.Password != "pass" || got.Username != "1234567:user" || len(got.ServerAddrs) != 1 {
		t.Fatalf("load: ok=%v creds=%+v", ok, got)
	}

	dropTeamsStored(0)
	if _, ok := loadTeamsStored(0, time.Now()); ok {
		t.Fatal("drop did not remove the entry")
	}
}
