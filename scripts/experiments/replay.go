// Independent timing client for the isolated, read-only V1000 replay experiment.
package main

import (
	"encoding/json"
	"fmt"
	"net/http"
	"os"
	"sort"
	"sync"
	"time"
)

type input struct {
	Port    int
	Product int64
	Token   string
	Mode    string
}

func replay(client *http.Client, endpoint string, cfg input) bool {
	req, err := http.NewRequest(http.MethodGet, endpoint, nil)
	if err != nil {
		return false
	}
	req.Header.Set("token", cfg.Token)
	res, err := client.Do(req)
	if err != nil {
		return false
	}
	defer res.Body.Close()
	var payload struct {
		Code any
		Data struct {
			ProductID int64
			Revision  int
			Latest    int
		}
	}
	return res.StatusCode == http.StatusOK && res.Header.Get("X-Replay-Thread") == cfg.Mode &&
		json.NewDecoder(res.Body).Decode(&payload) == nil && fmt.Sprint(payload.Code) == "200" &&
		payload.Data.ProductID == cfg.Product && payload.Data.Revision == 1000 && payload.Data.Latest == 1000
}

func main() {
	var cfg input
	if json.NewDecoder(os.Stdin).Decode(&cfg) != nil || cfg.Port < 18100 || cfg.Port > 46100 ||
		cfg.Product < 1 || cfg.Token == "" || os.Getenv("COMPOSE_PROJECT_NAME") != "storytelling-acceptance" {
		fmt.Fprintln(os.Stderr, "Expected local acceptance fixture")
		os.Exit(1)
	}
	const concurrency, requests = 12, 120
	endpoint := fmt.Sprintf("http://127.0.0.1:%d/api/erp/inventory/replay?productId=%d&revision=1000", cfg.Port, cfg.Product)
	client := &http.Client{
		Timeout:       30 * time.Second,
		Transport:     &http.Transport{MaxIdleConnsPerHost: concurrency},
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
	}
	times := make([]float64, requests)
	jobs := make(chan int, requests)
	for i := range times {
		jobs <- i
	}
	close(jobs)
	var wg sync.WaitGroup
	start := time.Now()
	for i := 0; i < concurrency; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for n := range jobs {
				t := time.Now()
				if !replay(client, endpoint, cfg) {
					return
				}
				times[n] = time.Since(t).Seconds() * 1000
			}
		}()
	}
	wg.Wait()
	elapsed := time.Since(start).Seconds()
	sort.Float64s(times)
	if times[0] == 0 {
		fmt.Fprintln(os.Stderr, "Incomplete or incorrect local replay")
		os.Exit(1)
	}
	fmt.Printf("{\"throughput\":%.2f,\"p95Ms\":%.2f}\n", requests/elapsed, times[113])
}
