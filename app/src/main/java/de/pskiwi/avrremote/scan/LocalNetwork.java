/*
 * Copyright the original author or authors.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package de.pskiwi.avrremote.scan;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketException;
import java.net.URL;
import java.net.URLConnection;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.system.ErrnoException;
import android.system.OsConstants;
import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.EmulationDetector;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.log.Privacy;

/**
 * Einzige Quelle für den Zustand des lokalen Netzes: ob ein WLAN da ist, welches
 * {@link Network} dazu gehört und welche IPv4-Adresse das Gerät darin hat.
 *
 * Löst WiFiInfo und IFConfig ab. WiFiInfo hing an getDhcpInfo() und
 * getAllNetworks() - beide seit API 31 deprecated -, IFConfig rief als Notnagel
 * "ifconfig" über Runtime.exec() auf, was auf keiner unterstützten
 * Android-Version mehr etwas liefert. Beides beantwortet LinkProperties direkt,
 * und zwar auch außerhalb von DHCP, wo getDhcpInfo() nur Nullen zurückgab.
 *
 * Der zweite Grund für die Klasse: unter Local Network Protection (Pflicht ab
 * Android 17) muss jeder Socket ins lokale Netz an genau dieses Network gebunden
 * werden, nicht nur der Suchlauf. {@link #bind(Socket, InetAddress)},
 * {@link #bind(DatagramSocket)} und {@link #openConnection(URL)} sind die Quelle
 * dafür - und sie lassen einen Socket ungebunden, wo Android die Bindung
 * verweigert, siehe {@link #refusedByVpn(SocketException)}.
 */
public final class LocalNetwork {

	/** Wechsel des WLAN-Zustands, gemeldet auf dem Main-Thread. */
	public interface IWiFiListener {
		void wifiChanged(boolean connected);

		/**
		 * Ein WLAN ist weg, ein anderes noch da und gebunden - ob das
		 * verlorene gerade gebunden war oder schon vorher abgeloest wurde.
		 * Fuer wifiChanged() ist das kein Wechsel, verbunden war und ist man -
		 * aber eine Verbindung ueber das verlorene Netz ist tot.
		 */
		void wifiSwitched();
	}

	public LocalNetwork(Context ctx) {
		this.connectivity = (ConnectivityManager) ctx
				.getSystemService(Context.CONNECTIVITY_SERVICE);
		appContext = ctx.getApplicationContext();
	}

	/**
	 * Einmalig beim Start registrieren.
	 *
	 * Bewusst ohne addCapability(NET_CAPABILITY_INTERNET): NetworkRequest.Builder
	 * setzt per Default nur NOT_RESTRICTED/TRUSTED/NOT_VPN, und
	 * registerNetworkCallback meldet alle passenden Netze, nicht nur das
	 * Default-Netz. Damit bleibt genau die Eigenschaft erhalten, die der alte
	 * Zwei-Schritt aus getActiveNetwork() + getAllNetworks() mühsam nachgebildet
	 * hat: ein WLAN ohne Internet - Router mit totem WAN, Captive Portal, bewusst
	 * isoliertes AV-Netz - zählt neben aktivem Mobilfunk als verbunden. Der
	 * Receiver ist dann da, auch wenn das WLAN nicht das Default-Netz ist.
	 *
	 * Der Listener läuft über den Main-Handler, weil der abgelöste
	 * BroadcastReceiver in onReceive() auch auf dem Main-Thread lief - so
	 * kommen die WLAN-Wechsel in derselben Reihenfolge bei EnableManager an. Die
	 * Handler-Überladung von registerNetworkCallback() wäre der direktere Weg,
	 * ist aber erst API 26 und damit oberhalb von minSdk 24 - handler.post() im
	 * Callback leistet dasselbe ohne Versionsweiche.
	 *
	 * Ein bereits verbundenes WLAN meldet registerNetworkCallback von selbst nach,
	 * für "gar kein WLAN" gibt es dagegen keine Meldung: onLost kommt nur für ein
	 * Netz, das vorher verfügbar war. Der abgelöste BroadcastReceiver bekam
	 * NETWORK_STATE_CHANGED_ACTION sticky zugestellt und hat StatusFlag.WLAN
	 * deshalb immer sofort definiert. Ohne das Nachziehen unten bliebe das Flag
	 * beim Start ohne WLAN undefiniert - und ConfigurationAssistant.checkStatus
	 * zeigt "WLAN nicht aktiv" genau dann nicht an, wenn es zutrifft.
	 *
	 * Verzögert, weil die Nachmeldung über einen Binder-Thread kommt und synchron
	 * nicht zu haben ist: was nach SEED_DELAY nicht gemeldet wurde, gibt es auch
	 * nicht. Kommt sie später doch, korrigiert sie das Flag - die umgekehrte
	 * Richtung darf es nicht geben, ein gemeldetes WLAN nachträglich als "kein
	 * WLAN" zu überschreiben würde den Dialog für den falschen Fall aufmachen.
	 */
	public void register(Handler handler, IWiFiListener listener) {
		this.handler = handler;
		this.listener = listener;
		final NetworkRequest request = new NetworkRequest.Builder()
				.addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build();
		connectivity.registerNetworkCallback(request, callback);
		// Einmal beim Start, weil es sonst nirgends auftaucht: welche
		// Schnittstellen dieses Geraet ueberhaupt hat. Das ist die Eingabe von
		// isDirectlyConnected(), und es ist der einzige Weg, Ethernet oder
		// Tethering in einem eingeschickten Log zu sehen - ein Network sind die
		// nicht, der Callback oben meldet sie also nie.
		Logger.info("LocalNetwork: interfaces " + getLocalAddresses());
		handler.postDelayed(new Runnable() {
			public void run() {
				notifyListenerIfNothingReported();
			}
		}, SEED_DELAY);
	}

	/** Ist ein WLAN mit brauchbarer IPv4-Adresse da ? */
	public boolean isConnected() {
		return boundNetwork != null && getIPv4() != null;
	}

	/** Das WLAN, an das Sockets zu binden sind, oder null. */
	public Network getNetwork() {
		return boundNetwork;
	}

	/**
	 * Socket an das WLAN binden, vor dem connect() - aber nur fuer ein Ziel, das
	 * im WLAN selbst liegt. Ohne Bindung nimmt der Verbindungsaufbau das
	 * Default-Netz, und das ist neben aktivem Mobilfunk nicht das WLAN; der
	 * Receiver waere dann ueber Mobilfunk zu suchen und die Verbindung
	 * scheitert. Genau das Szenario, das die Netzerkennung hier muehsam als
	 * "verbunden" erkennt.
	 *
	 * Die Einschraenkung auf das eigene Subnetz ist kein Detail: gebunden wird
	 * an ein Network, und {@link #register} fragt nur TRANSPORT_WIFI ab. Ein
	 * Receiver, der an einer anderen direkt angeschlossenen Schnittstelle haengt
	 * - Ethernet im Dock oder am Fernseher, Tethering, ein VPN -, waere mit
	 * Bindung auf die WLAN-Routingtabelle festgenagelt und unerreichbar, obwohl
	 * ihn ein ungebundener Socket nach Ziel erreicht. Das Binden nuetzt nur
	 * dort, wo das Ziel im WLAN liegt, und genau dort wird es getan.
	 *
	 * Ist kein WLAN bekannt, das Ziel nicht darin oder die Bindung von einem VPN
	 * verweigert, bleibt der Socket ungebunden: der Aufrufer kommt sonst gar nicht mehr zum Zug, und
	 * ungebunden ist nicht hoffnungslos - siehe {@link #mayConnect(String)}. Wer
	 * wiederholt aufbaut, fragt vorher dort; hier wird nichts verweigert.
	 */
	public static void bind(Socket socket, InetAddress target)
			throws IOException {
		final Network n = boundNetwork;
		if (n != null && belongsToWiFi(target)) {
			try {
				n.bindSocket(socket);
			} catch (SocketException x) {
				refusedByVpn(x);
				return;
			}
			setBinding(BINDING_ACCEPTED, ACCEPTED_TEXT);
		}
	}

	/** Wie {@link #bind(Socket, InetAddress)}, fuer einen Host aus der Konfiguration. */
	public static void bind(Socket socket, String host) throws IOException {
		bind(socket, resolve(host));
	}

	/**
	 * Fuer den SSDP-Suchlauf, und als einziger Aufruf ohne Ziel ohne
	 * Subnetz-Pruefung: das Ziel ist die Multicast-Gruppe 239.255.255.250, die in
	 * keinem Subnetz liegt. Ueber welche Schnittstelle die M-SEARCH hinausgeht, entscheidet
	 * genau diese Bindung - ohne sie sucht der Suchlauf im Default-Netz.
	 */
	public static void bind(DatagramSocket socket) throws IOException {
		final Network n = boundNetwork;
		if (n != null) {
			try {
				n.bindSocket(socket);
			} catch (SocketException x) {
				refusedByVpn(x);
				return;
			}
			setBinding(BINDING_ACCEPTED, ACCEPTED_TEXT);
		}
	}

	/**
	 * Wie {@link #bind(Socket, InetAddress)}, fuer das HTTP-Scraping.
	 *
	 * Network.openConnection() bindet erst beim Verbindungsaufbau, in seiner
	 * eigenen Socket-Factory - eine Ablehnung liesse sich dort nicht mehr
	 * abfangen. Deshalb vorher ein Wegwerf-Socket: er bekommt dieselbe Antwort,
	 * und die HTTP-Abrufe sind selten genug, dass er nichts kostet.
	 */
	public static URLConnection openConnection(URL url) throws IOException {
		final Network n = boundNetwork;
		if (n != null && belongsToWiFi(resolve(url.getHost()))
				&& mayBind(n)) {
			return n.openConnection(url);
		}
		return url.openConnection();
	}

	private static boolean mayBind(Network n) throws IOException {
		try (Socket probe = new Socket()) {
			n.bindSocket(probe);
		} catch (SocketException x) {
			refusedByVpn(x);
			return false;
		}
		setBinding(BINDING_ACCEPTED, ACCEPTED_TEXT);
		return true;
	}

	/**
	 * {@link #isInBoundNetwork(InetAddress)}, und haelt fest, warum ein Ziel
	 * ungebunden bleibt. Ohne die Zeile saehe ein Log fuer ein Ziel ausserhalb
	 * des WLANs genauso aus wie fuer eine erfolgreiche Bindung.
	 *
	 * "Ausserhalb" nur, wenn es wirklich beurteilt wurde: ein nicht
	 * aufloesbares oder IPv6-Ziel und ein WLAN, dessen Adresse noch nicht da
	 * ist - das Fenster zwischen onAvailable und DHCP -, sagen nichts darueber,
	 * wo der Receiver steht. Als "outside" gemeldet, schickten sie einen Leser
	 * auf die Suche nach einem falschen Subnetz.
	 */
	private static boolean belongsToWiFi(InetAddress target) {
		if (isInBoundNetwork(target)) {
			return true;
		}
		if (!(target instanceof Inet4Address)) {
			setBinding(BINDING_BAD_TARGET, "skipped: target " + target
					+ " is unresolvable or not IPv4 -> socket stays unbound");
		} else if (wifiIPv4() == null) {
			setBinding(BINDING_NO_ADDRESS,
					"skipped: the WiFi has no IPv4 address yet -> socket stays unbound");
		} else {
			setBinding(BINDING_OUTSIDE, "skipped: " + target.getHostAddress()
					+ " is outside the WiFi subnet -> socket stays unbound");
		}
		return false;
	}

	/**
	 * Hat ein VPN die Bindung verweigert ? Dann kehrt der Aufruf zurueck und der
	 * Socket bleibt ungebunden, jeder andere Fehler wird weitergeworfen.
	 *
	 * Gilt ein VPN fuer diese App und ist es nicht umgehbar - der Normalfall bei
	 * WireGuard, OpenVPN und den meisten kommerziellen VPNs -, lehnt Android die
	 * Bindung an jedes andere Netz mit EPERM ab. Ohne diesen Ausweg scheiterten
	 * Telnet, HTTP und Suchlauf in jeder Runde. Ungebunden laeuft der Socket wie
	 * bis 1.6.1 ins VPN, und nimmt das VPN das lokale Netz aus ("LAN
	 * zulassen"), kommt er so direkt beim Receiver an.
	 *
	 * Gefragt wird die Bindung selbst und nicht, ob ein VPN aktiv ist: ein
	 * umgehbares VPN laesst sie zu, und dort bleibt es beim WLAN - auch wenn
	 * das VPN das lokale Netz in den Tunnel schickt.
	 */
	private static void refusedByVpn(SocketException x) throws SocketException {
		final Throwable cause = x.getCause();
		if (!(cause instanceof ErrnoException)
				|| ((ErrnoException) cause).errno != OsConstants.EPERM) {
			throw x;
		}
		setBinding(BINDING_REFUSED,
				"refused with EPERM (VPN?) -> sockets stay unbound");
	}

	/**
	 * Loggt nur den Wechsel, und zwar auch den ersten: ein Suchlauf kommt hier
	 * rund tausendmal vorbei, aus 16 Threads, und das Log wuerde von einer
	 * Zeile pro Socket zugeschuettet. Ohne die erste Meldung dagegen stuende
	 * nirgends, ob ueberhaupt gebunden wurde - "gebunden", "Ziel ausserhalb
	 * des WLANs" und "kein WLAN" saehen gleich aus.
	 *
	 * Der Text geht zusaetzlich nach {@link #describeBinding()}, weil die eine
	 * Zeile im Ringpuffer nach ein paar Minuten Verbindung verdraengt ist.
	 * Laufen zwei Threads mit verschiedenen Befunden gleichzeitig durch - im
	 * Suchlauf moeglich -, kann die zuletzt geloggte Zeile vom Endstand
	 * abweichen; der Bericht liest deshalb den Stand, nicht das Log.
	 */
	private static void setBinding(int state, String text) {
		bindingText = text;
		if (binding.getAndSet(state) != state) {
			Logger.info("binding " + text);
		}
	}

	/**
	 * Zuletzt festgestellter Umgang mit der Bindung, fuer den Kopf des
	 * Feedback-Berichts: im Standard-Logmodus ist die Log-Zeile dazu meist
	 * laengst aus dem Ringpuffer verdraengt, wenn jemand Feedback schickt.
	 */
	public static String describeBinding() {
		final String text = bindingText;
		return text == null ? "none yet (no socket to the WiFi was set up)"
				: text;
	}

	/** Liegt das Ziel im Subnetz des gebundenen WLANs ? */
	private static boolean isInBoundNetwork(InetAddress target) {
		if (!(target instanceof Inet4Address)) {
			// Nicht aufloesbar, oder IPv6, das der Prefix-Vergleich nicht
			// beurteilt: nicht binden. Ein Ziel, das es nicht gibt, ist auch
			// gebunden nicht zu erreichen.
			return false;
		}
		final LinkProperties properties = linkProperties;
		if (properties == null) {
			return false;
		}
		for (LinkAddress address : properties.getLinkAddresses()) {
			if (address.getAddress() instanceof Inet4Address
					&& sameSubnet(address.getAddress().getAddress(),
							target.getAddress(), address.getPrefixLength())) {
				return true;
			}
		}
		return false;
	}

	private static InetAddress resolve(String host) {
		try {
			return InetAddress.getByName(host);
		} catch (UnknownHostException x) {
			return null;
		}
	}

	/**
	 * Lohnt ein Verbindungsversuch zu dieser Adresse ? Mit gebundenem WLAN
	 * immer. Sonst nur, wenn die Adresse in einem Subnetz liegt, an dem dieses
	 * Geraet direkt haengt: ohne Bindung nimmt der Socket die Default-Route, und
	 * eine lokale Adresse ist von dort - Mobilfunk - nicht erreichbar. Jede
	 * Runde des Reconnect-Loops zahlte dafuer den vollen Connect-Timeout, ohne je
	 * ankommen zu koennen (gemessen: 2500ms pro Runde, Pixel 8 gegen einen
	 * AVR-3310).
	 *
	 * Gefragt wird nach der Adresse, nicht nach dem Transport des Default-Netzes.
	 * Ein Socket ohne Bindung erreicht das direkt angeschlossene Subnetz *jeder*
	 * Schnittstelle, auch wenn die Default-Route ins Mobilfunknetz zeigt - genau
	 * deshalb gibt es Local Network Protection ueberhaupt. Drei Faelle, die eine
	 * Sperre auf "Default-Route ist Mobilfunk" ausgeschlossen haette und die die
	 * Adressfrage ohne Fallunterscheidung richtig beantwortet: Ethernet am Geraet
	 * neben aktivem Mobilfunk, ein Ethernet ohne WAN (das bleibt nicht
	 * Default-Netz, {@link #register} meldet es ohnehin nicht) und der eigene
	 * Hotspot, dessen Schnittstelle gar kein Network ist. In allen drei ist der
	 * Receiver erreichbar, und eine Sperre haette ihn dauerhaft unerreichbar
	 * gemacht.
	 *
	 * Geprueft wird {@link #boundNetwork} und nicht StatusFlag.WLAN: das Flag
	 * laeuft ueber einen Handler-Post und kann dem Feld hinterherhinken, und ein
	 * Connect, der geklappt haette, darf nicht an einem veralteten Wert
	 * scheitern.
	 */
	public static boolean mayConnect(String host) {
		if (boundNetwork != null) {
			return true;
		}
		if (appContext == null) {
			// JVM-Test: es gibt keine Preferences und keinen Application-Context,
			// der danach fragen koennte.
			return true;
		}
		if (EmulationDetector.isEmulator()) {
			// wie in ConfigurationAssistant.checkStatus und AVRScanner.scan: im
			// Emulator taugt die Netzerkennung nicht als Grundlage.
			return true;
		}
		if (isDirectlyConnected(host)) {
			return true;
		}
		return AVRSettings.isUseMobileNetwork(appContext);
	}

	/**
	 * Waits until the system has reported a Wi-Fi, at most {@code millis}. A tap
	 * on the home screen widget may have started the process just now, and a
	 * socket opened before the report would not be bound. Not on the main
	 * thread.
	 */
	public static void awaitNetwork(long millis) throws InterruptedException {
		if (appContext == null) {
			return;
		}
		final long end = System.nanoTime() + millis * 1000000L;
		while (boundNetwork == null && !anyReported
				&& System.nanoTime() < end) {
			Thread.sleep(10);
		}
	}

	/**
	 * Für den Bericht: er nennt keine Adressen, also muss er sagen, wie sie
	 * zueinander liegen. Läuft auf dem Main-Thread, ein Hostname wird deshalb
	 * nicht aufgelöst.
	 */
	public static String describeSubnet(String host) {
		if (!host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
			return "unknown (host name)";
		}
		return isDirectlyConnected(host) ? "yes" : "no";
	}

	/**
	 * Liegt der Host in einem Subnetz, an dem dieses Geraet direkt haengt ?
	 *
	 * Ueber java.net und nicht ueber den ConnectivityManager, weil genau die
	 * Schnittstellen zaehlen, die dort kein Network sind - Tethering vor allem.
	 * Bei jeder Unklarheit true: die Sperre dahinter darf im Zweifel nichts
	 * verhindern, sie spart nur Timeouts.
	 */
	static boolean isDirectlyConnected(String host) {
		final InetAddress target;
		try {
			target = InetAddress.getByName(host);
		} catch (UnknownHostException x) {
			// Nicht aufloesbar: dann ist dort auch nichts zu erreichen. Der
			// Aufrufer faellt auf die Einstellung zurueck.
			return false;
		}
		if (!(target instanceof Inet4Address)) {
			// Der Prefix-Vergleich unten ist IPv4. Nicht sperren, was er nicht
			// beurteilen kann.
			return true;
		}
		try {
			final Enumeration<NetworkInterface> interfaces = NetworkInterface
					.getNetworkInterfaces();
			if (interfaces == null) {
				return true;
			}
			while (interfaces.hasMoreElements()) {
				final NetworkInterface ni = interfaces.nextElement();
				if (ni.isLoopback() || !ni.isUp()) {
					continue;
				}
				for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
					if (ia.getAddress() instanceof Inet4Address
							&& sameSubnet(ia.getAddress().getAddress(),
									target.getAddress(),
									ia.getNetworkPrefixLength())) {
						return true;
					}
				}
			}
		} catch (Exception x) {
			Logger.debug("interface lookup failed " + x);
			return true;
		}
		return false;
	}

	/**
	 * Gleiches IPv4-Subnetz ? Vergleicht die ersten prefixLength Bits. Paketprivat
	 * fuer {@link de.pskiwi.avrremote.scan.LocalNetworkTest} - das ist die eine
	 * Stelle hier, die sich auf der JVM pruefen laesst.
	 */
	static boolean sameSubnet(byte[] a, byte[] b, int prefixLength) {
		if (a.length != 4 || b.length != 4 || prefixLength < 0
				|| prefixLength > 32) {
			return false;
		}
		int rest = prefixLength;
		for (int i = 0; i < 4 && rest > 0; i++) {
			final int mask = rest >= 8 ? 0xFF : (0xFF << (8 - rest)) & 0xFF;
			if (((a[i] ^ b[i]) & mask) != 0) {
				return false;
			}
			rest -= 8;
		}
		return true;
	}

	/**
	 * Alle lokalen IPv4-Adressen samt Schnittstelle, fuer den Feedback-Report.
	 * Beantwortet, was hier keine Hardware beantworten kann: ob ein Geraet sein
	 * lokales Netz per Ethernet oder Tethering bekommt - {@link #getNetwork()} und
	 * damit die Bindung gibt es dort nicht, {@link #mayConnect(String)} laesst es
	 * trotzdem durch.
	 */
	public static String getLocalAddresses() {
		final StringBuilder sb = new StringBuilder();
		try {
			final Enumeration<NetworkInterface> interfaces = NetworkInterface
					.getNetworkInterfaces();
			while (interfaces != null && interfaces.hasMoreElements()) {
				final NetworkInterface ni = interfaces.nextElement();
				if (ni.isLoopback() || !ni.isUp()) {
					continue;
				}
				for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
					if (ia.getAddress() instanceof Inet4Address) {
						Privacy.get().phone(ia.getAddress().getHostAddress());
						sb.append(sb.length() == 0 ? "" : " ")
								.append(ni.getName()).append(":")
								.append(ia.getAddress().getHostAddress())
								.append("/")
								.append(ia.getNetworkPrefixLength());
					}
				}
			}
		} catch (Exception x) {
			return "unavailable (" + x + ")";
		}
		return sb.length() == 0 ? "none" : sb.toString();
	}

	/** Eigene IPv4-Adresse samt Prefix-Länge, oder null. */
	public LinkAddress getIPv4() {
		return wifiIPv4();
	}

	private static LinkAddress wifiIPv4() {
		final LinkProperties properties = linkProperties;
		if (properties == null) {
			return null;
		}
		for (LinkAddress address : properties.getLinkAddresses()) {
			if (address.getAddress() instanceof Inet4Address) {
				return address;
			}
		}
		return null;
	}

	/** "wlan0" und ähnlich, nur für das Log. */
	public String getInterfaceName() {
		final LinkProperties properties = linkProperties;
		return properties == null ? null : properties.getInterfaceName();
	}

	public String getErrorCause() {
		if (boundNetwork == null) {
			return "WiFi not connected";
		}
		if (getIPv4() == null) {
			return "no IPv4 address";
		}
		return "no error";
	}

	@Override
	public String toString() {
		final LinkAddress address = getIPv4();
		if (address != null) {
			Privacy.get().phone(address.getAddress().getHostAddress());
		}
		return "LocalNetwork [" + getInterfaceName() + "] "
				+ (address == null ? "no address" : address.getAddress()
						.getHostAddress() + "/" + address.getPrefixLength());
	}

	/**
	 * Gebunden wird an das zuletzt verfuegbare WLAN. Mehrere zugleich gibt es
	 * aber doch - STA+STA, make-before-break beim Wechsel, das lokale Netz
	 * einer anderen App -, und deshalb fuehrt der Callback alle verfuegbaren
	 * mit: geht das gebundene verloren, faellt er auf das zuletzt verfuegbare
	 * der verbliebenen zurueck. Vorher blieb boundNetwork dann null und
	 * StatusFlag.WLAN false, obwohl ein WLAN da war, bis zum naechsten Wechsel.
	 */
	private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {

		@Override
		public void onAvailable(Network n) {
			available.remove(n);
			available.add(n);
			boundNetwork = n;
			linkProperties = connectivity.getLinkProperties(n);
			notifyListener(true, "available");
		}

		/**
		 * onAvailable kommt, bevor DHCP fertig ist - die LinkProperties tragen
		 * dann noch keine IPv4-Adresse, und genau die braucht der Suchlauf
		 * ({@link #getIPv4()}). Dass sie nachkommt, steht im Log; fuer den
		 * Listener aendert die Meldung nichts - StatusFlag.WLAN steht seit
		 * onAvailable schon auf true, und AVRApplication loest nur bei einem
		 * Wechsel etwas aus. Der Suchlauf liest getIPv4() ohnehin frisch.
		 */
		@Override
		public void onLinkPropertiesChanged(Network n, LinkProperties lp) {
			if (n.equals(boundNetwork)) {
				final LinkAddress before = getIPv4();
				linkProperties = lp;
				final LinkAddress after = getIPv4();
				if (before == null && after != null) {
					notifyListener(true, "address arrived");
				} else if (before != null && !sameAddress(before, after)) {
					// Kein Wechsel fuer den Listener - das WLAN ist ja noch da -,
					// aber fuer bind(): welches Ziel im WLAN liegt, haengt am
					// Praefix, und ein Roaming in ein anderes Subnetz waere im
					// Log sonst unsichtbar. Nur bei geaenderter IPv4-Adresse,
					// der Callback kommt auch fuer DNS und Routen.
					Logger.info("LocalNetwork: WiFi address changed from "
							+ before + " " + LocalNetwork.this);
				}
			}
		}

		@Override
		public void onLost(Network n) {
			available.remove(n);
			if (!n.equals(boundNetwork)) {
				// Make-before-break: onAvailable hat schon auf das neue
				// umgebunden, aber eine Verbindung von vorher laeuft noch ueber
				// dieses hier. Welches ein Socket hat, weiss nur er - also im
				// Zweifel einmal zu oft neu verbinden statt auf seinen Timeout
				// zu warten.
				notifyListener(true, "lost, another stays bound", true);
				return;
			}
			if (available.isEmpty()) {
				boundNetwork = null;
				linkProperties = null;
				notifyListener(false, "lost");
			} else {
				final Network fallback = available.get(available.size() - 1);
				boundNetwork = fallback;
				linkProperties = connectivity.getLinkProperties(fallback);
				notifyListener(true, "lost, falling back to another", true);
			}
		}
	};

	/**
	 * Adresse und Praefix, sonst nichts: LinkAddress.equals() vergleicht auch
	 * Flags und Scope, die sich bei einer DHCP-Verlaengerung aendern koennen,
	 * und das Log meldete dann einen Wechsel, der keiner war. bind() haengt nur
	 * an diesen beiden.
	 */
	private static boolean sameAddress(LinkAddress a, LinkAddress b) {
		return b != null && a.getAddress().equals(b.getAddress())
				&& a.getPrefixLength() == b.getPrefixLength();
	}

	/**
	 * Der Seed aus {@link #register}: meldet nur, wenn sonst noch niemand etwas
	 * gemeldet hat.
	 */
	private synchronized void notifyListenerIfNothingReported() {
		if (!reported) {
			// nicht "lost": es war nie eines da, und ein Log soll keinen
			// Abbruch zeigen, den es nicht gab
			notifyListener(false, "not present at startup");
		}
	}

	private void notifyListener(boolean connected, String event) {
		notifyListener(connected, event, false);
	}

	/**
	 * Synchronisiert, und zwar einschließlich des post(): der Callback meldet
	 * aus einem Binder-Thread, der Seed aus dem Main-Thread, und es reicht
	 * nicht, nur das Merkmal unter einem Schloss zu führen. Sonst entscheidet
	 * der Seed "noch nichts gemeldet", onAvailable postet dazwischen sein "WLAN
	 * da", und das "kein WLAN" des Seeds reiht sich dahinter ein. StatusFlag.WLAN
	 * stünde dann auf false, obwohl das Netz da ist, und nichts käme nach, um
	 * das zu berichtigen: für ein bereits verfügbares Netz meldet sich der
	 * Callback kein zweites Mal. Unter dem Schloss postet, wer zuerst meldet,
	 * auch zuerst.
	 */
	private synchronized void notifyListener(final boolean connected,
			String event, final boolean switched) {
		reported = true;
		anyReported = true;
		Logger.info("LocalNetwork: WiFi " + event + " " + this);
		final Handler h = handler;
		final IWiFiListener l = listener;
		if (h == null || l == null) {
			return;
		}
		h.post(new Runnable() {
			public void run() {
				l.wifiChanged(connected);
				if (switched) {
					l.wifiSwitched();
				}
			}
		});
	}

	private final ConnectivityManager connectivity;
	/**
	 * Alle gerade verfuegbaren WLANs, das zuletzt verfuegbare hinten. Ohne
	 * Sperre: nur der Callback fasst die Liste an, und der wird nacheinander
	 * auf einem Thread aufgerufen.
	 */
	private final List<Network> available = new ArrayList<>();
	// Statisch, weil die Sockets an Stellen entstehen, die den Objektgraphen
	// nicht erreichen: Connector sitzt tief in core/ und wird vom Reconnect-Loop
	// gebaut, HTTPSupport und AVRTargetTester sind reine Utility-Klassen. Es gibt
	// genau eine LocalNetwork-Instanz (AVRApplication.onCreate) und damit genau
	// einen Schreiber. Bewusst nicht bindProcessToNetwork(): das wirkt auf alles
	// im Prozess, auch auf Verbindungen, die gar nicht ins lokale Netz gehen.
	// Auf dem Binder-Thread des Callbacks geschrieben, von jedem Thread gelesen.
	private static volatile Network boundNetwork;
	// Statisch aus demselben Grund wie boundNetwork daneben: bind() ist
	// statisch und braucht das Praefix, um ein Ziel im WLAN von einem ausserhalb
	// zu unterscheiden. Geschrieben wird beides im selben Callback, aber nicht
	// atomar: ein bind() genau dazwischen paart das neue Netz mit dem alten
	// Praefix. Hingenommen - das kostet hoechstens einen Verbindungsversuch,
	// und ein gemeinsamer Halter muesste durch jeden Leser hier.
	private static volatile LinkProperties linkProperties;
	private volatile Handler handler;
	private volatile IWiFiListener listener;
	/**
	 * Hat schon einmal jemand etwas gemeldet ? Nur unter dem Monitor dieser
	 * Instanz angefasst, siehe {@link #notifyListener} und {@link #register}.
	 */
	private boolean reported;
	/** The same for {@link #awaitNetwork(long)}, which is static. */
	private static volatile boolean anyReported;
	/**
	 * Drei Sekunden, nicht eine: die Nachmeldung eines bereits verbundenen
	 * Netzes kommt über einen Binder-Thread und hat keine zugesicherte Frist,
	 * während der Main-Thread beim Start gerade AVRRemote aufbaut. Zu früh
	 * gemeldet hiesse "kein WLAN" für ein vorhandenes, und der Assistent
	 * bekäme einen Grund, den falschen Dialog zu zeigen. Zu spät kostet
	 * nichts: gebraucht wird das Flag erst, wenn der Verbindungsversuch
	 * aufgegeben hat, und das dauert länger.
	 */
	private static final long SEED_DELAY = 3000;

	/**
	 * Fuer {@link #mayConnect(String)}. Statisch und volatile wie boundNetwork
	 * daneben: geschrieben wird im Konstruktor auf dem Main-Thread, gelesen vom
	 * Reconnect-Thread und von den HTTP-Threads.
	 */
	private static volatile Context appContext;
	/** Zuletzt geloggter Stand, siehe {@link #setBinding(int, String)}. */
	private static final AtomicInteger binding = new AtomicInteger();
	/** Text zum letzten Befund, siehe {@link #describeBinding()}. */
	private static volatile String bindingText;
	private static final int BINDING_ACCEPTED = 1;
	private static final int BINDING_REFUSED = 2;
	private static final int BINDING_OUTSIDE = 3;
	private static final int BINDING_BAD_TARGET = 4;
	private static final int BINDING_NO_ADDRESS = 5;
	private static final String ACCEPTED_TEXT = "accepted -> sockets bind to the WiFi";
}
