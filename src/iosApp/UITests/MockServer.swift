import Foundation

/// The test's own line to tools/mock-server, for doing what another member of the group would do.
struct MockServer {
    /// "http://127.0.0.1:8090", without a trailing slash.
    let base: String

    struct Reply: CustomStringConvertible {
        /// 0 when the server could not be reached; [error] then says why.
        var status = 0
        var json: [String: Any] = [:]
        var error = ""

        var description: String { "HTTP \(status) \(json) \(error)" }
    }

    /// Blocks until the server answers: the test has nothing else to do meanwhile.
    func send(_ method: String, _ path: String, body: [String: Any]? = nil, token: String? = nil) -> Reply {
        let reply = attempt(method, path, body: body, token: token)
        // The runner's first connection has timed out once. Only repeat what is safe to repeat.
        if reply.status == 0 && (method == "GET" || path == "/_mock/reset") {
            return attempt(method, path, body: body, token: token)
        }
        return reply
    }

    private func attempt(_ method: String, _ path: String, body: [String: Any]?, token: String?) -> Reply {
        guard let url = URL(string: base + path) else { return Reply(error: "bad URL \(base + path)") }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 10)
        request.httpMethod = method
        if let token { request.setValue(token, forHTTPHeaderField: "Authorization") }
        if let body {
            request.httpBody = try? JSONSerialization.data(withJSONObject: body)
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }

        let box = Box()
        let done = DispatchSemaphore(value: 0)
        URLSession.shared.dataTask(with: request) { data, response, error in
            box.data = data
            box.status = (response as? HTTPURLResponse)?.statusCode ?? 0
            box.error = error.map { "\($0)" } ?? ""
            done.signal()
        }.resume()
        if done.wait(timeout: .now() + 15) == .timedOut { return Reply(error: "timed out") }

        let json = box.data.flatMap { try? JSONSerialization.jsonObject(with: $0) } as? [String: Any]
        return Reply(status: box.status, json: json ?? [:], error: box.error)
    }

    /// A token for one of the accounts. Every account the tests use has the same password.
    func login(_ email: String) -> String? {
        send("POST", "/api/collections/users/auth-with-password",
             body: ["identity": email, "password": "password123"]).json["token"] as? String
    }

    /// `/api/gp/state` as [email] sees it.
    func state(email: String) -> [String: Any]? {
        guard let token = login(email) else { return nil }
        let reply = send("GET", "/api/gp/state", token: token)
        return reply.status == 200 ? reply.json : nil
    }

    /// Filled on URLSession's queue and read only after the semaphore.
    private final class Box: @unchecked Sendable {
        var data: Data?
        var status = 0
        var error = ""
    }
}
