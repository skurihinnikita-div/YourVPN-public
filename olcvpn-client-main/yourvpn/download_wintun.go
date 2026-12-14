package main

import (
	"archive/zip"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"time"
)

func main() {
	url := "https://www.wintun.net/builds/wintun-0.14.1.zip"
	fmt.Println("Скачивание wintun.dll...")

	client := &http.Client{
		Timeout: 120 * time.Second,
		Transport: &http.Transport{
			ForceAttemptHTTP2: false,
			DisableCompression: true,
		},
	}

	req, err := http.NewRequest("GET", url, nil)
	if err != nil {
		fmt.Fprintf(os.Stderr, "Ошибка создания запроса: %v\n", err)
		os.Exit(1)
	}
	req.Header.Set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")

	var resp *http.Response
	for i := 0; i < 3; i++ {
		resp, err = client.Do(req)
		if err == nil && resp.StatusCode == 200 {
			break
		}
		if resp != nil {
			resp.Body.Close()
		}
		fmt.Printf("Попытка %d не удалась: %v, повтор через 2с...\n", i+1, err)
		time.Sleep(2 * time.Second)
	}
	if err != nil || resp == nil || resp.StatusCode != 200 {
		fmt.Fprintf(os.Stderr, "Ошибка загрузки после 3 попыток: %v\n", err)
		os.Exit(1)
	}
	defer resp.Body.Close()

	fmt.Printf("Размер файла: %d байт\n", resp.ContentLength)

	tmpDir := `C:\tmp\wintun`
	if err := os.MkdirAll(tmpDir, 0755); err != nil {
		fmt.Fprintf(os.Stderr, "Ошибка создания директории: %v\n", err)
		os.Exit(1)
	}

	zipPath := filepath.Join(tmpDir, "wintun.zip")
	f, err := os.Create(zipPath)
	if err != nil {
		fmt.Fprintf(os.Stderr, "Ошибка создания zip файла: %v\n", err)
		os.Exit(1)
	}

	buf := make([]byte, 32*1024)
	written := int64(0)
	for {
		n, err := resp.Body.Read(buf)
		if n > 0 {
			if _, wErr := f.Write(buf[:n]); wErr != nil {
				fmt.Fprintf(os.Stderr, "Ошибка записи: %v\n", wErr)
				f.Close()
				os.Exit(1)
			}
			written += int64(n)
		}
		if err == io.EOF {
			break
		}
		if err != nil {
			fmt.Fprintf(os.Stderr, "Ошибка чтения: %v (записано %d байт)\n", err, written)
			f.Close()
			os.Exit(1)
		}
	}
	f.Close()
	fmt.Printf("Записано %d байт\n", written)

	rc, err := zip.OpenReader(zipPath)
	if err != nil {
		fmt.Fprintf(os.Stderr, "Ошибка открытия zip: %v\n", err)
		os.Exit(1)
	}
	defer rc.Close()

	var target *zip.File
	for _, file := range rc.File {
		if file.Name == "wintun/bin/amd64/wintun.dll" {
			target = file
			break
		}
	}
	if target == nil {
		fmt.Fprintf(os.Stderr, "wintun.dll не найден в архиве. Доступные файлы:\n")
		for _, file := range rc.File {
			fmt.Fprintf(os.Stderr, "  %s\n", file.Name)
		}
		os.Exit(1)
	}

	nativeDir := `C:\GitHub\YPTUN+\olcvpn-client-main\yourvpn\desktopApp\build\generated\desktopNativeResources\native`
	if err := os.MkdirAll(nativeDir, 0755); err != nil {
		fmt.Fprintf(os.Stderr, "Ошибка создания native директории: %v\n", err)
		os.Exit(1)
	}

	src, err := target.Open()
	if err != nil {
		fmt.Fprintf(os.Stderr, "Ошибка открытия файла в архиве: %v\n", err)
		os.Exit(1)
	}
	defer src.Close()

	destPath := filepath.Join(nativeDir, "wintun.dll")
	dst, err := os.Create(destPath)
	if err != nil {
		fmt.Fprintf(os.Stderr, "Ошибка создания dest файла: %v\n", err)
		os.Exit(1)
	}
	defer dst.Close()

	if _, err := io.Copy(dst, src); err != nil {
		fmt.Fprintf(os.Stderr, "Ошибка извлечения файла: %v\n", err)
		os.Exit(1)
	}

	fmt.Println("wintun.dll успешно загружен в native директорию")
}