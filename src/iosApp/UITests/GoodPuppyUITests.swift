import UIKit
import XCTest

/// Walks through the iOS app against tools/mock-server, taking a screenshot at every step.
///
/// A failed check doesn't end a test: CI minutes on macOS are expensive, so every run should show as
/// many screens as it can. Each test resets the server and finds its own way to its starting screen.
///
/// The test process reads (from xcodebuild's `TEST_RUNNER_` variables):
/// - `GP_MOCK_URL`: the mock server, also handed to the app as `GP_BASE_URL`.
/// - `GP_SCREENSHOT_DIR`: where to put plain PNG copies of the screenshots (the simulator can write
///   to the Mac's disk).
final class GoodPuppyUITests: XCTestCase {
    /// Language picker to sign-out, with live updates and a notification in between.
    @MainActor
    func test1OwnerWalkthrough() {
        continueAfterFailure = true
        let ui = Driver(self, prefix: "1")
        ui.start()

        ui.chooseLanguageOnFirstLaunch()
        ui.signInAsOwner()
        ui.checkHome()
        ui.relaunchKeepsSession()
        ui.visitLedgerAndShop()
        ui.checkSettings()
        ui.checkDarkMode()
        ui.addPoints()
        ui.receiveRedemptionRequest()
        ui.approveFromNotification()
        ui.signOut()
    }

    @MainActor
    func test2InviteLink() {
        continueAfterFailure = true
        let ui = Driver(self, prefix: "2")
        ui.start()

        ui.openInviteLink()
    }

    @MainActor
    func test3SignUpToInviteCode() {
        continueAfterFailure = true
        let ui = Driver(self, prefix: "3")
        ui.start()

        ui.signUpAndShowInvite()
    }
}

// MARK: - Steps

@MainActor
private final class Driver {
    private let test: XCTestCase
    private let prefix: String
    private var shots = 0
    private var dumps = 0
    private var failedSignIns = 0

    private let app = XCUIApplication()
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
    private let server: MockServer
    private let screenshotDir: URL?

    /// Height of the tab bar and the home indicator, which cover the bottom of the tab pages.
    private let tabBarInset: CGFloat = 110

    init(_ test: XCTestCase, prefix: String) {
        self.test = test
        self.prefix = prefix
        let environment = ProcessInfo.processInfo.environment
        server = MockServer(base: environment["GP_MOCK_URL"] ?? "http://localhost:8090")
        screenshotDir = environment["GP_SCREENSHOT_DIR"].map { URL(fileURLWithPath: $0, isDirectory: true) }
    }

    /// Fresh server data, then the app pointed at it.
    func start() {
        let reply = server.send("POST", "/_mock/reset", body: ["scenario": "default"])
        if reply.status != 200 {
            XCTFail("The mock server at \(server.base) did not reset: \(reply)")
        }
        launch()
    }

    private func launch() {
        app.launchEnvironment["GP_BASE_URL"] = server.base
        app.launch()
    }

    /// The session is in the Keychain; this is the only check that it comes back.
    func relaunchKeepsSession() {
        step("relaunch keeps the session")
        app.terminate()
        launch()
        expect("Hi, Alex", timeout: 60)
        snap("relaunched")
    }

    // MARK: First launch and sign-in

    func chooseLanguageOnFirstLaunch() {
        step("first launch: language picker")
        if expect("Elige tu idioma", timeout: 90) {
            snap("language-picker")
            tap("English")
            snap("language-english")
            // "Continuar · Continue"
            tapContaining("Continuar")
        }
        expect("Welcome to GoodPuppy")
        snap("welcome")
    }

    func signInAsOwner() {
        step("sign in as owner@test.local")
        signIn("owner@test.local", greeting: "Hi, Alex", expectPermissionPrompt: true)
    }

    private func signIn(_ email: String, greeting: String, expectPermissionPrompt: Bool) {
        goToWelcome()
        tap("I already have an account")
        expect("Email")
        snap("login")
        enter(email, into: "Email")
        enter("password123", into: "Password")
        snap("login-filled")
        // The return key submits.
        app.typeText("\n")

        var prompted = false
        var pressedButton = false
        let started = Date()
        let arrived = waitUntil(45) {
            if !prompted { prompted = self.allowNotifications() }
            self.dismissSavePassword()
            if self.has(greeting) && (prompted || !expectPermissionPrompt) { return true }
            // Should the return key do nothing, use the button.
            if !pressedButton && Date().timeIntervalSince(started) > 10
                && self.has("Password") && self.has("Sign in") {
                pressedButton = true
                self.fail("the return key did not submit the login form; pressing the button")
                self.tap("Sign in")
            }
            return false
        }
        if !arrived {
            if !has(greeting) {
                failedSignIns += 1
                fail("\"\(greeting)\" did not appear after signing in")
            } else {
                fail("the notification permission alert never appeared")
            }
        }
    }

    func checkHome() {
        step("home")
        guard ensureHome() else { return }
        expectContaining("105 PuppyPoints")
        expectContaining("1 redemption waiting for approval")
        expect("Movie night")
        snap("home")
    }

    // MARK: Tabs

    func visitLedgerAndShop() {
        step("ledger")
        guard ensureHome() else { return }
        tapTab("Ledger")
        expect("Everything is recorded with its reason.")
        expect("Did the dishes")
        snap("ledger")

        step("shop")
        tapTab("Shop")
        expect("New reward")
        expect("Breakfast in bed")
        snap("shop")
    }

    func checkSettings() {
        step("settings")
        guard ensureHome() else { return }
        tapTab("Settings")
        expect("Language")
        snap("settings-top")

        let hint = query(containing: "iPhone decides when an app may check in the background")
        if !scroll(to: hint, bottomInset: tabBarInset) {
            fail("the iOS notification hint is not on the settings page")
        }
        snap("settings-notifications")
        if query(containing: "Instant notifications").firstMatch.exists {
            fail("iOS must not offer the \"Instant notifications\" toggle")
        }
        if !has("Choose what to notify") {
            fail("\"Choose what to notify\" is missing from settings")
        }
        if has("Allow notifications") {
            fail("settings still asks to allow notifications after the permission was granted")
        }
    }

    func checkDarkMode() {
        step("dark mode")
        if !has("Dark mode") { ensureRunning() }
        let light = brightness()
        tap("Dark mode")
        pause(1)
        snap("dark-current-page")
        let dark = brightness()
        if dark > light - 0.2 {
            fail("the screen did not get darker (brightness \(light) before, \(dark) after)")
        }
        if ensureHome() { snap("dark-home") }
        // Back to light, so that the remaining screenshots compare with the website.
        tap("Dark mode")
        pause(1)
    }

    // MARK: Points

    func addPoints() {
        step("add points through the sheet")
        guard ensureHome() else { return }
        // The "±" button, whose description is its accessibility label.
        let button = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@ OR label == %@", "Add or remove", "±"))
        if button.firstMatch.waitForExistence(timeout: 15) {
            reveal(button.firstMatch, bottomInset: tabBarInset)
            press(button.firstMatch)
        } else {
            fail("the ± button is not on the home page")
            return
        }
        guard expect("Amount") else { return }
        snap("points-sheet")
        enter("5", into: "Amount")
        enter("Good walk", into: "Reason")
        snap("points-sheet-filled")
        app.typeText("\n")
        if !waitUntil(10, { !self.has("Amount") }) {
            fail("the return key did not save the points; pressing Save")
            tap("Save")
            if !waitUntil(10, { !self.has("Amount") }) {
                snap("points-sheet-stuck")
                // Close it by touching the dimmed page above it.
                app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.08)).tap()
            }
        }
        expectContaining("110 PuppyPoints")
        snap("points-added")
        if let state = server.state(email: "owner@test.local") {
            print("Server balances after adding points: \(state["members"] ?? "?")")
        }
    }

    // MARK: Realtime

    func receiveRedemptionRequest() {
        step("redemption requested by the puppy while the app is open")
        guard ensureHome() else { return }
        guard let token = server.login("puppy@test.local") else {
            XCTFail("Could not sign the puppy in on the mock server")
            return
        }
        let rewards = server.send("GET", "/api/collections/rewards/records?perPage=50", token: token)
        let items = rewards.json["items"] as? [[String: Any]] ?? []
        guard let reward = items.first(where: { $0["title"] as? String == "Extra walk" })?["id"] as? String else {
            XCTFail("No \"Extra walk\" reward on the mock server: \(rewards)")
            return
        }
        let request = server.send("POST", "/api/gp/redemptions/request", body: ["reward_id": reward], token: token)
        guard request.status == 200 else {
            XCTFail("The mock server refused the redemption request: \(request)")
            return
        }
        let pending = server.state(email: "puppy@test.local")?["pending"] as? Int ?? 2
        let pendingText = pending == 1
            ? "1 redemption waiting for approval"
            : "\(pending) redemptions waiting for approval"

        // The banner only stays for a few seconds, so watch for it and the page together.
        let banner = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", "wants to redeem")).firstMatch
        var sawBanner = false
        var sawUpdate = false
        _ = waitUntil(30) {
            if !sawBanner && banner.exists {
                sawBanner = true
                self.snap("notification-banner")
            }
            if !sawUpdate && self.query(containing: pendingText).firstMatch.exists {
                sawUpdate = true
            }
            return sawBanner && sawUpdate
        }
        if !sawUpdate {
            fail("the page did not update live: \"\(pendingText)\" never appeared")
        }
        if !sawBanner {
            fail("no notification banner appeared")
            checkNotificationCenter()
        }
        _ = waitUntil(10) { !banner.exists }
        snap("realtime-update")
    }

    /// The Approve button of the notification itself, which goes through the notification delegate
    /// and not through any screen of the app.
    func approveFromNotification() {
        step("approve the request from its notification")
        guard let before = server.state(email: "owner@test.local")?["pending"] as? Int, before > 0 else {
            fail("nothing is pending on the mock server")
            return
        }
        let top = springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.0))
        let bottom = springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.8))
        top.press(forDuration: 0.1, thenDragTo: bottom)
        pause(2)
        snap("notification-center-request")
        let note = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", "wants to redeem")).firstMatch
        if note.waitForExistence(timeout: 5) {
            note.press(forDuration: 1.5)
            let approve = springboard.buttons["Approve"]
            if !approve.waitForExistence(timeout: 3) {
                // With other notifications around, the first long press only fans out the stack.
                note.press(forDuration: 1.5)
            }
            if approve.waitForExistence(timeout: 5) {
                snap("notification-actions")
                approve.tap()
                let decided = waitUntil(20) {
                    (self.server.state(email: "owner@test.local")?["pending"] as? Int) == before - 1
                }
                if !decided { fail("the server never received the approval") }
            } else {
                fail("long-pressing the notification showed no Approve button")
                attach(springboard.debugDescription, name: "\(prefix)-notification-actions-tree")
            }
        } else {
            fail("the request is not in Notification Center")
            attach(springboard.debugDescription, name: "\(prefix)-notification-center-tree")
        }
        XCUIDevice.shared.press(.home)
        pause(1)
        app.activate()
        pause(3)
        snap("after-approval")
    }

    /// Tells a notification that was posted without a banner from one that was never posted.
    private func checkNotificationCenter() {
        let top = springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.0))
        let bottom = springboard.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.8))
        top.press(forDuration: 0.1, thenDragTo: bottom)
        pause(2)
        snap("notification-center")
        let note = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", "wants to redeem")).firstMatch
        print("Notification present in Notification Center: \(note.exists)")
        attach(springboard.debugDescription, name: "\(prefix)-notification-center-tree")
        XCUIDevice.shared.press(.home)
        pause(1)
        app.activate()
    }

    func signOut() {
        step("sign out")
        guard ensureHome() else { return }
        tapTab("Settings")
        if scroll(to: query("Sign out"), bottomInset: tabBarInset) {
            press(query("Sign out").firstMatch)
        } else {
            fail("no \"Sign out\" button in settings")
        }
        expect("Get started")
        snap("signed-out")
    }

    // MARK: Invite link

    func openInviteLink() {
        step("invitation link goodpuppy://join?c=TESTCODE")
        goToWelcome()
        // Only ever with the app already running: started by the system, it would not get GP_BASE_URL.
        guard app.state == .runningForeground, let url = URL(string: "goodpuppy://join?c=TESTCODE") else {
            fail("the app is not in the foreground; not opening the link")
            return
        }
        let invitation = "Sam invited you to GoodPuppy"
        if #available(iOS 16.4, *) {
            XCUIDevice.shared.system.open(url)
            let confirm = springboard.buttons["Open"]
            if confirm.waitForExistence(timeout: 5) {
                snap("open-in-app-prompt")
                confirm.tap()
            }
            if !element(invitation).waitForExistence(timeout: 20) {
                fail("the system did not lead the link to the invitation; handing it to the app directly")
                app.open(url)
            }
        } else {
            XCTFail("Opening links needs iOS 16.4 or newer in the simulator")
        }
        expect(invitation)
        expect("Accept and create my account")
        snap("invitation")
    }

    // MARK: Sign-up

    func signUpAndShowInvite() {
        step("sign up and show the invitation QR code")
        goToWelcome()
        tap("Get started")
        expect("What's your name?")
        tap("p3")
        tap("Owner")
        enter("Nova", into: "Your name")
        snap("profile")
        tap("Continue")

        expect("Create your account")
        // The checkbox sits at the left edge. Touching the middle of its label could hit one of the
        // links in it and open the browser.
        let label = query(containing: "I am 18 or older").firstMatch
        if label.waitForExistence(timeout: 10) {
            reveal(label)
            app.coordinate(withNormalizedOffset: .zero)
                .withOffset(CGVector(dx: 35, dy: label.frame.minY + 11))
                .tap()
        } else {
            fail("no age checkbox on the account form")
        }
        let email = "ui\(Int(Date().timeIntervalSince1970))@test.local"
        enter(email, into: "Email")
        enter("password123", into: "Password")
        snap("account-filled")
        app.typeText("\n")

        let invite = element("Invite your partner")
        var pressedButton = false
        let started = Date()
        let arrived = waitUntil(45) {
            self.dismissSavePassword()
            // Asked here only if the first test never got as far as being asked.
            _ = self.allowNotifications()
            if invite.exists { return true }
            if !pressedButton && Date().timeIntervalSince(started) > 10 && self.has("Create and continue") {
                pressedButton = true
                self.snap("account-not-submitted")
                self.tap("Create and continue")
            }
            return false
        }
        if !arrived {
            fail("the invitation page did not appear after creating the account")
        }
        pause(1)
        snap("invite-qr")

        // The code on screen is the one the server gave this account.
        let state = server.state(email: email)
        if let pair = state?["pair"] as? [String: Any], let code = pair["invite_code"] as? String, code.count > 4 {
            expect("\(code.prefix(4))-\(code.dropFirst(4))", timeout: 5)
        } else {
            XCTFail("The mock server has no invitation for \(email): \(String(describing: state))")
        }

        tap("I already shared it", timeout: 10)
        expect("Waiting for your partner")
        snap("invite-waiting")
    }

    // MARK: - Getting somewhere

    private func ensureRunning() {
        if app.state == .runningForeground { return }
        if app.state == .notRunning {
            XCTFail("The app is no longer running (crashed?); relaunching")
            launch()
        } else {
            app.activate()
        }
        _ = app.wait(for: .runningForeground, timeout: 15)
    }

    /// The home tab of a signed-in owner, by whatever it takes. False if there is no getting there;
    /// the caller then gives up its step, as waiting for each of its lookups would cost minutes.
    private func ensureHome() -> Bool {
        ensureRunning()
        // A sheet left open by a failed step covers the tabs.
        if has("Cerrar / Close") {
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.08)).tap()
            pause(1)
        }
        if has("Home") {
            // A page keeps its scroll position until it is left.
            if has("Ledger") { tapTab("Ledger") }
            tapTab("Home")
        }
        if element("Hi, Alex").waitForExistence(timeout: 5) { return true }
        if failedSignIns < 2 {
            print("Not on the owner's home page; signing in again")
            signIn("owner@test.local", greeting: "Hi, Alex", expectPermissionPrompt: false)
            if element("Hi, Alex").exists { return true }
        }
        snap("no-home")
        XCTFail("Not signed in as the owner; skipping this step")
        return false
    }

    /// The signed-out start page, from wherever the app is.
    private func goToWelcome() {
        ensureRunning()
        // A cold start shows only the paw for a while.
        let landmarks = ["Get started", "Elige tu idioma", "Settings", "Back", "I don't know this person",
                         "Use another account"]
        _ = waitUntil(60) { landmarks.contains { self.has($0) } }
        var relaunched = false
        for _ in 0..<8 {
            _ = allowNotifications()
            dismissSavePassword()
            if element("Get started").waitForExistence(timeout: 3) { return }
            if has("Elige tu idioma") {
                tap("English")
                tapContaining("Continuar")
            } else if has("I don't know this person") {
                tap("I don't know this person")
            } else if has("Use another account") {
                tap("Use another account")
            } else if has("Settings") {
                tapTab("Settings")
                if scroll(to: query("Sign out"), bottomInset: tabBarInset) {
                    press(query("Sign out").firstMatch)
                }
            } else if has("Back") {
                tap("Back")
            } else if !relaunched {
                relaunched = true
                app.terminate()
                launch()
            }
        }
        if !has("Get started") {
            fail("could not get to the welcome page")
        }
    }

    // MARK: - Finding

    // Compose exposes text and content descriptions as accessibility labels, but its element types
    // are not reliably the ones UIKit would use, so everything is searched by label among all types.

    private func query(_ label: String) -> XCUIElementQuery {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label))
    }

    private func query(containing text: String) -> XCUIElementQuery {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", text))
    }

    private func element(_ label: String) -> XCUIElement { query(label).firstMatch }

    private func has(_ label: String) -> Bool { element(label).exists }

    @discardableResult
    private func expect(_ label: String, timeout: TimeInterval = 20,
                        file: StaticString = #filePath, line: UInt = #line) -> Bool {
        if element(label).waitForExistence(timeout: timeout) { return true }
        fail("\"\(label)\" did not appear", file: file, line: line)
        return false
    }

    @discardableResult
    private func expectContaining(_ text: String, timeout: TimeInterval = 20,
                                  file: StaticString = #filePath, line: UInt = #line) -> Bool {
        if query(containing: text).firstMatch.waitForExistence(timeout: timeout) { return true }
        fail("nothing containing \"\(text)\" appeared", file: file, line: line)
        return false
    }

    /// The text field labelled [label]. The caption above it carries the same label.
    private func field(_ label: String) -> XCUIElement? {
        let matches = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label == %@ OR label BEGINSWITH %@", label, label + ","))
        guard matches.firstMatch.waitForExistence(timeout: 15) else { return nil }
        let all = matches.allElementsBoundByIndex
        let inputs: [XCUIElement.ElementType] = [.textField, .secureTextField, .textView, .searchField]
        return all.first { inputs.contains($0.elementType) }
            ?? all.max { $0.frame.midY < $1.frame.midY }
    }

    // MARK: - Touching

    /// Touches by position: what Compose reports as "hittable" can't be relied on.
    private func press(_ element: XCUIElement) {
        element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    }

    /// Page titles often repeat the text of the button below them, so the lowest match wins.
    private func tap(_ label: String, timeout: TimeInterval = 20,
                     file: StaticString = #filePath, line: UInt = #line) {
        guard expect(label, timeout: timeout, file: file, line: line) else { return }
        var matches = query(label).allElementsBoundByIndex
        // A keyboard key can carry the same label as a button.
        let keyboard = app.keyboards.firstMatch
        if keyboard.exists {
            let top = keyboard.frame.minY
            let above = matches.filter { $0.frame.midY < top }
            if !above.isEmpty { matches = above }
        }
        guard let target = matches.max(by: { $0.frame.midY < $1.frame.midY }) else { return }
        reveal(target)
        press(target)
        pause(0.5)
    }

    private func tapContaining(_ text: String, file: StaticString = #filePath, line: UInt = #line) {
        guard expectContaining(text, file: file, line: line) else { return }
        let target = query(containing: text).firstMatch
        reveal(target)
        press(target)
        pause(0.5)
    }

    /// The tab bar is the bottom strip of the screen; page content may scroll underneath it.
    private func tapTab(_ label: String, file: StaticString = #filePath, line: UInt = #line) {
        guard expect(label, file: file, line: line) else { return }
        let screen = app.frame
        let visible = query(label).allElementsBoundByIndex.filter { $0.frame.midY < screen.maxY }
        guard let target = visible.max(by: { $0.frame.midY < $1.frame.midY }) else {
            fail("no \"\(label)\" tab on screen", file: file, line: line)
            return
        }
        press(target)
        pause(1)
    }

    private func enter(_ text: String, into label: String,
                       file: StaticString = #filePath, line: UInt = #line) {
        guard let target = field(label) else {
            fail("no text field \"\(label)\"", file: file, line: line)
            return
        }
        reveal(target)
        press(target)
        let keyboard = app.keyboards.firstMatch
        if !keyboard.waitForExistence(timeout: 5) {
            // Perhaps only the caption was found: the field begins 6 points below it, 52 high.
            target.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 1))
                .withOffset(CGVector(dx: 0, dy: 32))
                .tap()
            if !keyboard.waitForExistence(timeout: 3) {
                dump("no keyboard after touching \"\(label)\"")
            }
        }
        // The first keyboard of a simulator may explain itself.
        let tutorial = keyboard.buttons["Continue"]
        if tutorial.exists { tutorial.tap() }
        pause(0.5)
        app.typeText(text)
        pause(0.5)
    }

    /// Scrolls until [element] is clear of the keyboard and whatever covers the bottom.
    private func reveal(_ element: XCUIElement, bottomInset: CGFloat = 20) {
        for _ in 0..<8 {
            guard element.exists else { return }
            let middle = element.frame.midY
            if middle > visibleBottom(bottomInset) {
                swipe(down: true)
            } else if middle < 50 {
                swipe(down: false)
            } else {
                return
            }
        }
    }

    /// Scrolls down until something matching [query] is on screen, whether or not the page lists it
    /// in the accessibility tree before that.
    private func scroll(to query: XCUIElementQuery, bottomInset: CGFloat) -> Bool {
        for _ in 0..<12 {
            let found = query.firstMatch
            if found.exists && found.frame.midY < visibleBottom(bottomInset) && found.frame.midY > 50 {
                return true
            }
            swipe(down: true)
        }
        return false
    }

    private func visibleBottom(_ inset: CGFloat) -> CGFloat {
        let keyboard = app.keyboards.firstMatch
        let bottom = app.frame.maxY - inset
        // On iOS 26 the keyboard's panel starts well above the frame reported for the keyboard.
        return keyboard.exists ? min(bottom, keyboard.frame.minY - 32) : bottom
    }

    /// Drags along the left margin, where there is nothing to press by accident.
    private func swipe(down: Bool) {
        let typing = app.keyboards.firstMatch.exists
        let upper = app.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: typing ? 0.2 : 0.35))
        let lower = app.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: typing ? 0.5 : 0.7))
        if down {
            lower.press(forDuration: 0.05, thenDragTo: upper)
        } else {
            upper.press(forDuration: 0.05, thenDragTo: lower)
        }
        pause(0.8)
    }

    // MARK: - System dialogs

    private func allowNotifications() -> Bool {
        let allow = springboard.buttons["Allow"]
        guard allow.exists else { return false }
        snap("notification-permission")
        allow.tap()
        return true
    }

    private func dismissSavePassword() {
        for host in [app, springboard] {
            let notNow = host.buttons["Not Now"]
            if notNow.exists { notNow.tap() }
        }
    }

    // MARK: - Evidence

    private func step(_ name: String) {
        print("STEP \(prefix): \(name)")
        ensureRunning()
    }

    /// Attaches a screenshot to the result bundle and writes it as a PNG.
    private func snap(_ name: String) {
        shots += 1
        let file = "\(prefix)-\(String(format: "%02d", shots))-\(name)"
        let screenshot = XCUIScreen.main.screenshot()
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = file
        attachment.lifetime = .keepAlways
        test.add(attachment)
        write(screenshot.pngRepresentation, to: file + ".png")
    }

    private func attach(_ text: String, name: String) {
        let attachment = XCTAttachment(string: text)
        attachment.name = name
        attachment.lifetime = .keepAlways
        test.add(attachment)
        write(Data(text.utf8), to: name + ".txt")
    }

    private func write(_ data: Data, to name: String) {
        guard let screenshotDir else { return }
        do {
            try FileManager.default.createDirectory(at: screenshotDir, withIntermediateDirectories: true)
            try data.write(to: screenshotDir.appendingPathComponent(name))
        } catch {
            print("Could not write \(name): \(error)")
        }
    }

    /// The whole element tree and a screenshot, so that one run is enough to fix a lookup.
    private func dump(_ why: String) {
        dumps += 1
        let name = "\(prefix)-tree\(String(format: "%02d", dumps))"
        var text = "\(why)\napp.state = \(app.state.rawValue)\n\n"
        if app.state != .notRunning { text += app.debugDescription }
        if springboard.alerts.firstMatch.exists { text += "\n\n--- springboard ---\n" + springboard.debugDescription }
        attach(text, name: name)
        snap("problem")
        print("PROBLEM (\(name)): \(why)")
    }

    private func fail(_ message: String, file: StaticString = #filePath, line: UInt = #line) {
        dump(message)
        XCTFail("\(message) (element tree: \(prefix)-tree\(String(format: "%02d", dumps)))", file: file, line: line)
    }

    /// Mean brightness of the screen, 0 to 1.
    private func brightness() -> Double {
        guard let image = XCUIScreen.main.screenshot().image.cgImage else { return 0 }
        let side = 32
        var pixels = [UInt8](repeating: 0, count: side * side * 4)
        pixels.withUnsafeMutableBytes { (buffer: UnsafeMutableRawBufferPointer) -> Void in
            let context = CGContext(
                data: buffer.baseAddress, width: side, height: side, bitsPerComponent: 8,
                bytesPerRow: side * 4, space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
            context?.draw(image, in: CGRect(x: 0, y: 0, width: side, height: side))
        }
        var sum = 0
        for index in stride(from: 0, to: pixels.count, by: 4) {
            sum += Int(pixels[index]) + Int(pixels[index + 1]) + Int(pixels[index + 2])
        }
        return Double(sum) / Double(side * side * 3 * 255)
    }

    // MARK: - Waiting

    private func pause(_ seconds: TimeInterval) {
        Thread.sleep(forTimeInterval: seconds)
    }

    private func waitUntil(_ timeout: TimeInterval, _ condition: () -> Bool) -> Bool {
        let end = Date().addingTimeInterval(timeout)
        repeat {
            if condition() { return true }
            pause(0.3)
        } while Date() < end
        return false
    }
}
