// A device on the phone's hotspot: asks the phone for a name, then opens the page behind it.
package main

import (
	"context"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"time"
)

func main() {
	gateway := os.Args[1]
	url := os.Args[2]
	resolver := &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
			return new(net.Dialer).DialContext(ctx, network, net.JoinHostPort(gateway, "53"))
		},
	}
	dialer := &net.Dialer{Timeout: 10 * time.Second, Resolver: resolver}
	client := &http.Client{
		Timeout:   15 * time.Second,
		Transport: &http.Transport{DialContext: dialer.DialContext},
	}
	start := time.Now()
	response, err := client.Get(url)
	if err != nil {
		fmt.Println("CLIENT FAILED:", err)
		os.Exit(1)
	}
	defer response.Body.Close()
	size, err := io.Copy(io.Discard, response.Body)
	if err != nil {
		fmt.Println("CLIENT FAILED halfway:", err)
		os.Exit(1)
	}
	fmt.Printf("CLIENT OK: %s %s, %d bytes in %s\n", url, response.Status, size, time.Since(start).Round(time.Millisecond))
}
