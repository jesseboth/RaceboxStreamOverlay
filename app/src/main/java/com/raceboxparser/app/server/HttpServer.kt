package com.raceboxparser.app.server

import android.util.Log
import com.google.gson.Gson
import com.raceboxparser.app.model.RaceboxData
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

/**
 * HTTP server for serving Racebox data to web clients
 */
class HttpServer(
    private val port: Int, 
    private val raceboxDataFlow: StateFlow<RaceboxData>,
    private val isDemoMode: Boolean = false
) : NanoHTTPD(port) {
    
    companion object {
        private const val TAG = "HttpServer"
        private const val MIME_JSON = "application/json"
        private const val MIME_HTML = "text/html"
        private const val MIME_JS = "application/javascript"
    }
    
    private val gson = Gson()
    
    /**
     * Start the server
     */
    override fun start() {
        try {
            super.start(SOCKET_READ_TIMEOUT, false)
            Log.i(TAG, "Server started on port $port")
        } catch (e: IOException) {
            Log.e(TAG, "Failed to start server: ${e.message}")
            throw e
        }
    }
    
    /**
     * Handle incoming requests
     */
    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        Log.d(TAG, "Received request: $uri")
        
        return when {
            uri.equals("/api/data", ignoreCase = true) -> serveData()
            uri.equals("/api/speed", ignoreCase = true) -> serveSpeed()
            uri.equals("/api/gforce", ignoreCase = true) -> serveGForce()
            uri.equals("/", ignoreCase = true) -> serveIndex()
            uri.equals("/index.html", ignoreCase = true) -> serveIndex()
            else -> serveNotFound()
        }
    }
    
    /**
     * Serve the current Racebox data as JSON
     */
    private fun serveData(): Response {
        val data = raceboxDataFlow.value
        val json = gson.toJson(data)
        return newFixedLengthResponse(Response.Status.OK, MIME_JSON, json)
    }
    
    /**
     * Serve just the speed data as JSON
     */
    private fun serveSpeed(): Response {
        val speed = raceboxDataFlow.value.speed
        val json = "{\"speed\": $speed}"
        return newFixedLengthResponse(Response.Status.OK, MIME_JSON, json)
    }
    
    /**
     * Serve just the G-force data as JSON
     */
    private fun serveGForce(): Response {
        val data = raceboxDataFlow.value
        val json = "{\"x\": ${data.gForceX}, \"y\": ${data.gForceY}, \"z\": ${data.gForceZ}}"
        return newFixedLengthResponse(Response.Status.OK, MIME_JSON, json)
    }
    
    /**
     * Serve the index HTML page
     */
    private fun serveIndex(): Response {
        val html = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>Racebox Data Overlay</title>
                <style>
                    body {
                        font-family: Arial, sans-serif;
                        background-color: transparent;
                        color: white;
                        margin: 0;
                        padding: 0;
                    }
                    
                    .overlay {
                        position: fixed;
                        bottom: 20px;
                        right: 20px;
                        background-color: rgba(0, 0, 0, 0.8);
                        border: 2px solid #007BFF;
                        border-radius: 10px;
                        padding: 15px;
                        display: flex;
                        gap: 20px;
                    }
                    
                    .speed-section {
                        text-align: center;
                    }
                    
                    .speed-value {
                        font-size: 36px;
                        font-weight: bold;
                    }
                    
                    .speed-unit {
                        font-size: 14px;
                        color: #aaa;
                    }
                    
                    .gforce-section {
                        position: relative;
                        width: 120px;
                        height: 120px;
                        border: 1px solid rgba(255, 255, 255, 0.3);
                        border-radius: 50%;
                    }
                    
                    .gforce-dot {
                        position: absolute;
                        width: 10px;
                        height: 10px;
                        background-color: #22c55e;
                        border: 2px solid white;
                        border-radius: 50%;
                        transform: translate(-50%, -50%);
                        left: 50%;
                        top: 50%;
                    }
                    
                    .gforce-crosshair {
                        position: absolute;
                        top: 0;
                        left: 0;
                        width: 100%;
                        height: 100%;
                        pointer-events: none;
                    }
                    
                    .gforce-crosshair::before,
                    .gforce-crosshair::after {
                        content: '';
                        position: absolute;
                        background-color: rgba(255, 255, 255, 0.3);
                    }
                    
                    .gforce-crosshair::before {
                        top: 50%;
                        left: 0;
                        width: 100%;
                        height: 1px;
                    }
                    
                    .gforce-crosshair::after {
                        left: 50%;
                        top: 0;
                        width: 1px;
                        height: 100%;
                    }
                    
                    .status {
                        position: absolute;
                        top: 5px;
                        right: 5px;
                        width: 8px;
                        height: 8px;
                        border-radius: 50%;
                        background-color: #dc3545;
                    }
                    
                    .status.connected {
                        background-color: #28a745;
                    }
                </style>
            </head>
            <body>
                <div class="overlay">
                    <div class="status" id="status"></div>
                    
                    <div class="speed-section">
                        <div class="speed-value" id="speed">--</div>
                        <div class="speed-unit">km/h</div>
                    </div>
                    
                    <div class="gforce-section">
                        <div class="gforce-crosshair"></div>
                        <div class="gforce-dot" id="gforceDot"></div>
                    </div>
                    
                    ${if (isDemoMode) """
                    <div style="position: absolute; top: -25px; left: 0; right: 0; text-align: center; color: #ffc107; font-size: 12px; background-color: rgba(0,0,0,0.7); padding: 2px 5px; border-radius: 3px;">
                        DEMO MODE - No Device Connected
                    </div>
                    """ else ""}
                </div>
                
                <script>
                    // Get DOM elements
                    const speedElement = document.getElementById('speed');
                    const gforceDot = document.getElementById('gforceDot');
                    const statusElement = document.getElementById('status');
                    
                    // Variables
                    let maxGForce = 2.0; // Maximum G-force to display (circle edge)
                    
                    // Function to update the display with new data
                    function updateDisplay(data) {
                        if (!data) return;
                        
                        // Update speed
                        if ('speed' in data) {
                            speedElement.textContent = Math.round(data.speed);
                        }
                        
                        // Update G-force dot position
                        if ('gForceX' in data && 'gForceY' in data) {
                            // Calculate position (center is 50%, 50%)
                            const xPercent = 50 + (data.gForceX / maxGForce * 50);
                            const yPercent = 50 - (data.gForceY / maxGForce * 50); // Inverted Y-axis
                            
                            // Set dot position
                            gforceDot.style.left = xPercent + '%';
                            gforceDot.style.top = yPercent + '%';
                            
                            // Change dot color based on G-force intensity
                            const totalG = Math.sqrt(data.gForceX * data.gForceX + data.gForceY * data.gForceY);
                            if (totalG > 1.5) {
                                gforceDot.style.backgroundColor = '#ef4444'; // Red for extreme
                            } else if (totalG > 0.8) {
                                gforceDot.style.backgroundColor = '#f59e0b'; // Orange for high
                            } else {
                                gforceDot.style.backgroundColor = '#22c55e'; // Green for normal
                            }
                        }
                        
                        // Show connected status
                        statusElement.classList.add('connected');
                    }
                    
                    // Function to fetch data from the server
                    function fetchData() {
                        fetch('/api/data')
                            .then(response => {
                                if (!response.ok) {
                                    throw new Error('Network response was not ok');
                                }
                                return response.json();
                            })
                            .then(data => {
                                updateDisplay(data);
                            })
                            .catch(error => {
                                console.error('Error fetching data:', error);
                                statusElement.classList.remove('connected');
                            });
                    }
                    
                    // Fetch data every 200ms (5 times per second)
                    setInterval(fetchData, 200);
                    
                    // Initial fetch
                    fetchData();
                </script>
            </body>
            </html>
        """.trimIndent()
        
        return newFixedLengthResponse(Response.Status.OK, MIME_HTML, html)
    }
    
    /**
     * Serve a 404 Not Found response
     */
    private fun serveNotFound(): Response {
        return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_HTML, "<h1>404 Not Found</h1>")
    }
}
