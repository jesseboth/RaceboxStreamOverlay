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
                <title>Autocross Speed & G-Force Overlay</title>

                <style>
                    * {
                        margin: 0;
                        padding: 0;
                        box-sizing: border-box;
                    }

                    body {
                        font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;
                        height: 100vh;
                        overflow: hidden;
                        background: transparent;
                        color: white;
                    }

                    .data-display {
                        position: fixed;
                        bottom: 20px;
                        right: 20px;
                        background: rgba(14, 14, 14, 0.9);
                        color: white;
                        padding: 19px 24px;
                        border-radius: 8px;
                        border: 3px solid #007BFF;
                        box-shadow: 0 4px 12px rgba(0, 0, 0, 0.5);
                        display: flex;
                        align-items: center;
                        gap: 24px;
                        min-width: 300px;
                        transition: background-color 0.3s ease;
                    }

                    .status-dot {
                        position: absolute;
                        top: 8px;
                        right: 8px;
                        width: 6px;
                        height: 6px;
                        border-radius: 50%;
                        background: #dc3545;
                        box-shadow: 0 0 8px rgba(220, 53, 69, 0.6);
                        transition: all 0.3s ease;
                    }

                    .status-dot.good {
                        background: #28a745;
                        box-shadow: 0 0 8px rgba(40, 167, 69, 0.6);
                    }

                    .status-dot.high-latency {
                        background: #ffc107;
                        box-shadow: 0 0 8px rgba(255, 193, 7, 0.6);
                    }

                    .status-dot.offline {
                        background: #dc3545;
                        box-shadow: 0 0 8px rgba(220, 53, 69, 0.6);
                    }

                    .speed-section {
                        text-align: center;
                        display: flex;
                        flex-direction: column;
                        align-items: center;
                        min-width: 72px;
                    }

                    .speed-value {
                        font-size: 43px;
                        font-weight: bold;
                        width: 72px;
                    }

                    .speed-label {
                        font-size: 17px;
                        font-weight: normal;
                        color: #aaaaaa;
                        margin-top: 5px;
                    }

                    .g-force-section {
                        display: flex;
                        flex-direction: column;
                        align-items: center;
                    }

                    .g-force-circle {
                        position: relative;
                        width: 144px;
                        height: 144px;
                        border: 2px solid rgba(255, 255, 255, 0.2);
                        border-radius: 50%;
                        margin-bottom: 10px;
                        background: rgba(255, 255, 255, 0.05);
                    }

                    .g-force-dot {
                        position: absolute;
                        width: 12px;
                        height: 12px;
                        background: #22c55e;
                        border: 2px solid white;
                        border-radius: 50%;
                        transform: translate(-50%, -50%);
                        transition: all 0.1s ease;
                        box-shadow: 0 0 8px rgba(34, 197, 94, 0.6);
                        left: 50%;
                        top: 50%;
                    }

                    .g-force-dot.high {
                        background: #f59e0b;
                        box-shadow: 0 0 8px rgba(245, 158, 11, 0.6);
                    }

                    .g-force-dot.extreme {
                        background: #ef4444;
                        box-shadow: 0 0 8px rgba(239, 68, 68, 0.6);
                    }

                    .g-force-crosshairs {
                        position: absolute;
                        top: 50%;
                        left: 50%;
                        transform: translate(-50%, -50%);
                        width: 100%;
                        height: 100%;
                        pointer-events: none;
                    }

                    .g-force-crosshairs::before,
                    .g-force-crosshairs::after {
                        content: '';
                        position: absolute;
                        background: rgba(255, 255, 255, 0.3);
                    }

                    .g-force-crosshairs::before {
                        top: 50%;
                        left: 0;
                        width: 100%;
                        height: 1px;
                        transform: translateY(-50%);
                    }

                    .g-force-crosshairs::after {
                        left: 50%;
                        top: 0;
                        width: 1px;
                        height: 100%;
                        transform: translateX(-50%);
                    }

                    .g-force-labels {
                        display: flex;
                        justify-content: space-between;
                        width: 144px;
                        font-size: 12px;
                        color: #aaaaaa;
                        margin-top: 5px;
                    }

                    .g-force-max {
                        font-size: 12px;
                        color: #aaaaaa;
                        text-align: center;
                        margin-top: 5px;
                    }

                    /* Mobile optimizations */
                    @media (max-width: 768px) {
                        .data-display {
                            bottom: 10px;
                            right: 10px;
                            padding: 12px 16px;
                            gap: 15px;
                        }

                        .speed-value {
                            font-size: 28px;
                        }

                        .g-force-circle {
                            width: 100px;
                            height: 100px;
                        }

                        .g-force-labels {
                            width: 100px;
                        }
                    }
                    
                    /* Demo mode banner */
                    .demo-mode-banner {
                        position: absolute;
                        top: -25px;
                        left: 0;
                        right: 0;
                        text-align: center;
                        color: #ffc107;
                        font-size: 12px;
                        background-color: rgba(0,0,0,0.7);
                        padding: 2px 5px;
                        border-radius: 3px;
                    }
                </style>
            </head>
            <body>
                <div class="data-display">
                    <div class="status-dot offline" id="statusDot"></div>

                    <div class="speed-section">
                        <div class="speed-value" id="speedValue">--</div>
                        <div class="speed-label">mph</div>
                    </div>

                    <div class="g-force-section">
                        <div class="g-force-circle">
                            <div class="g-force-crosshairs"></div>
                            <div class="g-force-dot" id="gForceDot"></div>
                        </div>
                        <div class="g-force-labels">
                            <span>-2g</span>
                            <span>0</span>
                            <span>+2g</span>
                        </div>
                        <div class="g-force-max" id="maxGForce">Max: 0.0g</div>
                    </div>
                    
                    ${if (isDemoMode) """
                    <div class="demo-mode-banner">
                        DEMO MODE - No Device Connected
                    </div>
                    """ else ""}
                </div>

                <script>
                    // Wait for DOM to be fully loaded
                    document.addEventListener('DOMContentLoaded', function() {
                        // Get DOM elements
                        const speedElement = document.getElementById('speedValue');
                        const gforceDot = document.getElementById('gForceDot');
                        const statusDot = document.getElementById('statusDot');
                        const maxGForceElement = document.getElementById('maxGForce');
                        
                        // Variables
                        const maxGForce = 2.0; // Maximum G-force to display (circle edge)
                        let fetchTimer = null;
                        let maxGForceValue = 0;
                        
                        // Function to update the display with new data
                        function updateDisplay(data) {
                            try {
                                if (!data) return;
                                
                                // Update speed (convert from km/h to mph)
                                if ('speed' in data) {
                                    // Convert from km/h to mph (1 km/h = 0.621371 mph)
                                    const speedMph = data.speed * 0.621371;
                                    speedElement.textContent = Math.round(speedMph);
                                }
                                
                                // Update G-force dot position
                                if ('gForceX' in data && 'gForceY' in data) {
                                    // Calculate position (center is 50%, 50%)
                                    const xPercent = 50 + (data.gForceX / maxGForce * 50);
                                    const yPercent = 50 - (data.gForceY / maxGForce * 50); // Inverted Y-axis
                                    
                                    // Set dot position
                                    gforceDot.style.left = xPercent + '%';
                                    gforceDot.style.top = yPercent + '%';
                                    
                                    // Calculate total G-force
                                    const totalG = Math.sqrt(data.gForceX * data.gForceX + data.gForceY * data.gForceY);
                                    
                                    // Update max G-force if greater
                                    if (totalG > maxGForceValue) {
                                        maxGForceValue = totalG;
                                        maxGForceElement.textContent = 'Max: ' + maxGForceValue.toFixed(1) + 'g';
                                    }
                                    
                                    // Update dot class based on G-force intensity
                                    gforceDot.className = 'g-force-dot';
                                    if (totalG > 1.5) {
                                        gforceDot.classList.add('extreme');
                                    } else if (totalG > 0.8) {
                                        gforceDot.classList.add('high');
                                    }
                                }
                                
                                // Show connected status
                                statusDot.className = 'status-dot good';
                            } catch (e) {
                                console.error('Error updating display:', e);
                                statusDot.className = 'status-dot offline';
                            }
                        }
                        
                        // Function to fetch data from the server
                        function fetchData() {
                            try {
                                // Fetch data from the Racebox endpoint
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
                                        statusDot.className = 'status-dot offline';
                                    });
                            } catch (e) {
                                console.error('Error in fetch operation:', e);
                                statusDot.className = 'status-dot offline';
                            }
                        }
                        
                        // Start data polling
                        function startPolling() {
                            // Clear any existing timer
                            if (fetchTimer) {
                                clearInterval(fetchTimer);
                            }
                            
                            // Initial fetch
                            fetchData();
                            
                            // Set up polling at 200ms intervals
                            fetchTimer = setInterval(fetchData, 200);
                        }
                        
                        // Start polling
                        startPolling();
                        
                        // Handle page visibility changes
                        document.addEventListener('visibilitychange', function() {
                            if (document.hidden) {
                                // Page is hidden, stop polling
                                if (fetchTimer) {
                                    clearInterval(fetchTimer);
                                    fetchTimer = null;
                                }
                            } else {
                                // Page is visible again, restart polling
                                startPolling();
                            }
                        });
                    });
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
