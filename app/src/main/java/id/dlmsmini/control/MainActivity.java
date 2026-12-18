package id.dlmsmini.control;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final String TAG = "DLMSMini";
    private static final String BASE = "http://192.168.4.1";
    private static final String SERVICE_UUID = "6e400001-b5a3-f393-e0a9-e50e24dcca9e";
    private static final String RX_UUID = "6e400002-b5a3-f393-e0a9-e50e24dcca9e";
    private static final String TX_UUID = "6e400003-b5a3-f393-e0a9-e50e24dcca9e";
    private static final UUID SERVICE = UUID.fromString(SERVICE_UUID);
    private static final UUID RX = UUID.fromString(RX_UUID);
    private static final UUID TX = UUID.fromString(TX_UUID);
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout root, content, header;
    private TextView status, message;
    private Button wifiButton, bleButton, autoButton;
    private JSONObject state;
    private int selectedOutput = 0;
    private int selectedEqChannel = 0;
    private int selectedCrossOutput = 0;
    private int selectedEffectChannel = 0;
    private int selectedPreset = 0;
    private boolean busy = false;
    private final Map<String, SeekBar> seekBars = new HashMap<>();
    private final Map<String, Integer> seekMins = new HashMap<>();
    private final Map<String, Button> toggleButtons = new HashMap<>();
    private final Map<String, Spinner> namedSpinners = new HashMap<>();

    private BluetoothAdapter bluetoothAdapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rxChar, txChar;
    private boolean bleReady = false;
    private boolean writeBusy = false;
    private final ArrayDeque<byte[]> writeQueue = new ArrayDeque<>();
    private ByteArrayOutputStream stateBytes = new ByteArrayOutputStream();
    private byte[][] stateChunks;
    private int stateTotal = 0;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        buildUi();
        BluetoothManager manager = (BluetoothManager)getSystemService(BLUETOOTH_SERVICE);
        bluetoothAdapter = manager == null ? null : manager.getAdapter();
        setStatus("BELUM TERHUBUNG", "#FFB74D");
        connectAuto();
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
    private int color(String c) { return Color.parseColor(c); }

    private void buildUi() {
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(color("#050B12"));
        TextView title = new TextView(this);
        title.setText("MULTI AUDIO  •  DLMS MINI 2.4");
        title.setTextColor(color("#20DCE9")); title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(dp(16),dp(16),dp(16),dp(4));
        root.addView(title);

        header = new LinearLayout(this); header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(12),dp(6),dp(12),dp(8));
        status = new TextView(this); status.setTextColor(Color.WHITE); status.setTextSize(14);
        message = new TextView(this); message.setTextColor(color("#8FAEB8")); message.setTextSize(12);
        header.addView(status); header.addView(message);
        LinearLayout connectRow = new LinearLayout(this);
        autoButton = button("AUTO", "#07515C"); wifiButton = button("WI-FI", "#073B48"); bleButton = button("BLUETOOTH", "#073B48");
        connectRow.addView(autoButton,new LinearLayout.LayoutParams(0,dp(42),1));
        connectRow.addView(wifiButton,new LinearLayout.LayoutParams(0,dp(42),1));
        connectRow.addView(bleButton,new LinearLayout.LayoutParams(0,dp(42),1));
        header.addView(connectRow); root.addView(header);

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12),dp(4),dp(12),dp(24));
        scroll.addView(content); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);

        autoButton.setOnClickListener(v -> connectAuto());
        wifiButton.setOnClickListener(v -> connectWifi());
        bleButton.setOnClickListener(v -> startBleScan());
        buildControls();
    }

    private Button button(String text,String bg) {
        Button b=new Button(this);b.setText(text);b.setTextColor(Color.WHITE);b.setTextSize(11);
        b.setAllCaps(false);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color(bg)));
        return b;
    }
    private TextView label(String text,int size,String c) {
        TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(color(c));return t;
    }
    private void section(String title) {
        TextView t=label(title,15,"#20DCE9");t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setPadding(dp(12),dp(12),dp(8),dp(8));
        t.setBackgroundColor(color("#0B1721"));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(10);
        content.addView(t,p);
    }
    private LinearLayout row() {
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);l.setPadding(dp(4),dp(4),dp(4),dp(4));content.addView(l);return l;
    }
    private void buildControls() {
        content.removeAllViews();
        section("INPUT A / INPUT B");
        for(int i=0;i<2;i++){
            final int ch=i;
            TextView t=label(i==0?"INPUT A":"INPUT B",13,"#EAFBFF");content.addView(t);
            addSeek(i==0?"INPUT A GAIN":"INPUT B GAIN",0,100,67,v->sendSet("igain",ch+","+v),null);
            LinearLayout r=row();
            Button mute=button("MUTE", "#073B48"), invert=button("INVERT","#073B48");
            r.addView(mute,new LinearLayout.LayoutParams(0,dp(42),1));
            r.addView(invert,new LinearLayout.LayoutParams(0,dp(42),1));
            toggleButtons.put("INPUT_MUTE_"+ch,mute);toggleButtons.put("INPUT_INVERT_"+ch,invert);
            mute.setOnClickListener(v->{int on=getIntArray("inputMute",ch)==1?0:1;sendSet("imute",ch+","+on);});
            invert.setOnClickListener(v->{int on=getIntArray("inputInvert",ch)==1?0:1;sendSet("iinvert",ch+","+on);});
        }

        section("ROUTING INPUT A / B → OUTPUT 1–4");
        for(int o=0;o<4;o++){
            final int out=o;TextView t=label("OUTPUT "+(o+1),13,"#EAFBFF");content.addView(t);
            LinearLayout r=row();
            Button a=button("INPUT A", "#073B48"), b=button("INPUT B","#073B48");
            r.addView(a,new LinearLayout.LayoutParams(0,dp(40),1));r.addView(b,new LinearLayout.LayoutParams(0,dp(40),1));
            toggleButtons.put("ROUTE_A_"+out,a);toggleButtons.put("ROUTE_B_"+out,b);
            a.setOnClickListener(v->{int on=((getInt("routeA")>>out)&1)==1?0:1;sendSet("route","0,"+out+","+on);});
            b.setOnClickListener(v->{int on=((getInt("routeB")>>out)&1)==1?0:1;sendSet("route","1,"+out+","+on);});
        }

        section("OUTPUT CONTROL");
        Spinner outSpinner=spinner(new String[]{"OUTPUT 1","OUTPUT 2","OUTPUT 3","OUTPUT 4"});
        content.addView(outSpinner);outSpinner.setSelection(selectedOutput);
        outSpinner.setOnItemSelectedListener(new SimpleSelectListener(pos->{selectedOutput=pos;refreshControls();}));
        addSeek("OUTPUT GAIN",0,100,67,v->sendSet("oparam",selectedOutput+",5,"+v),null);
        addSeek("DELAY 0–300 ms",0,300,0,v->sendSet("delay",selectedOutput+","+v),null);
        LinearLayout outToggles=row();
        Button outMute=button("OUTPUT MUTE","#073B48"),outInv=button("OUTPUT INVERT","#073B48");
        outToggles.addView(outMute,new LinearLayout.LayoutParams(0,dp(42),1));outToggles.addView(outInv,new LinearLayout.LayoutParams(0,dp(42),1));
        toggleButtons.put("OUTPUT_MUTE",outMute);toggleButtons.put("OUTPUT_INVERT",outInv);
        outMute.setOnClickListener(v->{int on=getOutputParam(selectedOutput,6)==1?0:1;sendSet("oparam",selectedOutput+",6,"+on);});
        outInv.setOnClickListener(v->{int on=getOutputParam(selectedOutput,7)==1?0:1;sendSet("oparam",selectedOutput+",7,"+on);});

        section("10-BAND PARAMETRIC EQ");
        Spinner eqSpinner=spinner(new String[]{"INPUT A","INPUT B","OUTPUT 1","OUTPUT 2","OUTPUT 3","OUTPUT 4"});
        content.addView(eqSpinner);eqSpinner.setSelection(selectedEqChannel);
        eqSpinner.setOnItemSelectedListener(new SimpleSelectListener(pos->{selectedEqChannel=pos;refreshControls();}));
        for(int b=0;b<10;b++){
            final int band=b;
            addSeek("BAND "+(b+1)+" GAIN",0,24,12,v->sendSet("eq",selectedEqChannel+","+band+","+(v-12)),null);
            addSeek("BAND "+(b+1)+" FREQUENCY",0,100,50,v->sendSet("eqf",selectedEqChannel+","+band+","+logHz(v)),null);
            addSeek("BAND "+(b+1)+" Q FACTOR",30,1000,100,v->sendSet("eqq",selectedEqChannel+","+band+","+v),null);
        }

        section("CROSSOVER HPF / LPF");
        Spinner crossSpinner=spinner(new String[]{"OUTPUT 1","OUTPUT 2","OUTPUT 3","OUTPUT 4"});
        content.addView(crossSpinner);crossSpinner.setSelection(selectedCrossOutput);
        crossSpinner.setOnItemSelectedListener(new SimpleSelectListener(pos->{selectedCrossOutput=pos;refreshControls();}));
        LinearLayout crossToggles=row();
        Button hpf=button("HPF ON/OFF","#073B48"),lpf=button("LPF ON/OFF","#073B48");
        crossToggles.addView(hpf,new LinearLayout.LayoutParams(0,dp(42),1));crossToggles.addView(lpf,new LinearLayout.LayoutParams(0,dp(42),1));
        toggleButtons.put("HPF_TOGGLE",hpf);toggleButtons.put("LPF_TOGGLE",lpf);
        hpf.setOnClickListener(v->toggleCross(0));lpf.setOnClickListener(v->toggleCross(4));
        addSeek("HPF FREQUENCY",0,100,0,v->{int[] x=getCross();x[1]=logHz(v);sendCross(x);},null);
        addSeek("LPF FREQUENCY",0,100,50,v->{int[] x=getCross();x[5]=logHz(v);sendCross(x);},null);
        Spinner hpfSlope=spinner(new String[]{"HPF LR12","HPF LR24","HPF LR48"});
        content.addView(hpfSlope);namedSpinners.put("HPF_SLOPE",hpfSlope);
        final boolean[] firstHpfSlope={true};
        hpfSlope.setOnItemSelectedListener(new SimpleSelectListener(pos->{if(firstHpfSlope[0]){firstHpfSlope[0]=false;return;}int[] x=getCross();x[2]=pos;sendCross(x);}));
        Spinner lpfSlope=spinner(new String[]{"LPF LR12","LPF LR24","LPF LR48"});
        content.addView(lpfSlope);namedSpinners.put("LPF_SLOPE",lpfSlope);
        final boolean[] firstLpfSlope={true};
        lpfSlope.setOnItemSelectedListener(new SimpleSelectListener(pos->{if(firstLpfSlope[0]){firstLpfSlope[0]=false;return;}int[] x=getCross();x[6]=pos;sendCross(x);}));
        Spinner hpfType=spinner(new String[]{"HPF LINKWITZ-RILEY","HPF BUTTERWORTH","HPF BESSEL"});
        content.addView(hpfType);namedSpinners.put("HPF_TYPE",hpfType);
        final boolean[] firstHpfType={true};
        hpfType.setOnItemSelectedListener(new SimpleSelectListener(pos->{if(firstHpfType[0]){firstHpfType[0]=false;return;}int[] x=getCross();x[3]=pos;sendCross(x);}));
        Spinner lpfType=spinner(new String[]{"LPF LINKWITZ-RILEY","LPF BUTTERWORTH","LPF BESSEL"});
        content.addView(lpfType);namedSpinners.put("LPF_TYPE",lpfType);
        final boolean[] firstLpfType={true};
        lpfType.setOnItemSelectedListener(new SimpleSelectListener(pos->{if(firstLpfType[0]){firstLpfType[0]=false;return;}int[] x=getCross();x[7]=pos;sendCross(x);}));

        section("GATE / LIMITER");
        Spinner effectSpinner=spinner(new String[]{"INPUT A","INPUT B","OUTPUT 1","OUTPUT 2","OUTPUT 3","OUTPUT 4"});
        content.addView(effectSpinner);effectSpinner.setSelection(selectedEffectChannel);
        effectSpinner.setOnItemSelectedListener(new SimpleSelectListener(pos->{selectedEffectChannel=pos;refreshControls();}));
        addSeek("GATE THRESHOLD (-60..0 dB)",0,60,0,v->sendSet("effect",selectedEffectChannel+",0,0,"+(v-60)),null);
        addSeek("GATE RANGE (-80..0 dB)",0,80,0,v->sendSet("effect",selectedEffectChannel+",0,1,"+(v-80)),null);
        addSeek("LIMITER THRESHOLD (-24..0 dB)",0,24,24,v->sendSet("effect",selectedEffectChannel+",1,0,"+(v-24)),null);
        addSeek("LIMITER RATIO (1..20)",0,19,0,v->sendSet("effect",selectedEffectChannel+",1,1,"+(v+1)),null);
        addSeek("GATE ATTACK (1..100)",1,100,10,v->sendSet("effect",selectedEffectChannel+",0,2,"+v),null);
        addSeek("GATE RELEASE (10..500)",10,500,100,v->sendSet("effect",selectedEffectChannel+",0,3,"+v),null);
        addSeek("LIMITER ATTACK (1..100)",1,100,10,v->sendSet("effect",selectedEffectChannel+",1,2,"+v),null);
        addSeek("LIMITER RELEASE (10..500)",10,500,100,v->sendSet("effect",selectedEffectChannel+",1,3,"+v),null);

        section("PRESET MEMORY");
        Spinner presetSpinner=spinner(new String[]{"CUSTOM 1","CUSTOM 2","CUSTOM 3","CUSTOM 4","CUSTOM 5"});
        content.addView(presetSpinner);presetSpinner.setSelection(selectedPreset);
        presetSpinner.setOnItemSelectedListener(new SimpleSelectListener(pos->selectedPreset=pos));
        LinearLayout presetRow=row();
        Button load=button("PANGGIL","#07515C"),save=button("SIMPAN / TIMPA","#07515C"),del=button("HAPUS","#74343A");
        presetRow.addView(load,new LinearLayout.LayoutParams(0,dp(42),1));
        presetRow.addView(save,new LinearLayout.LayoutParams(0,dp(42),1));
        presetRow.addView(del,new LinearLayout.LayoutParams(0,dp(42),1));
        load.setOnClickListener(v->preset("load"));save.setOnClickListener(v->preset("save"));
        del.setOnClickListener(v->new android.app.AlertDialog.Builder(this).setMessage("Hapus CUSTOM "+(selectedPreset+1)+"?").setNegativeButton("BATAL",null).setPositiveButton("HAPUS",(d,w)->preset("delete")).show());
        TextView note=label("Kontrol audio diproses ESP32. Koneksi: Wi-Fi utama / BLE cadangan.",11,"#8FAEB8");
        note.setPadding(dp(8),dp(12),dp(8),dp(12));content.addView(note);
    }

    private interface SeekAction { void onValue(int value); }
    private void addSeek(String title,int min,int max,int initial,SeekAction action,TextView valueView) {
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(8),dp(5),dp(8),dp(5));
        TextView l=label(title,12,"#DDFBFF");box.addView(l);
        SeekBar seek=new SeekBar(this);seek.setMax(max-min);seek.setProgress(initial-min);box.addView(seek);seekBars.put(title,seek);seekMins.put(title,min);
        TextView val=label(String.valueOf(initial),11,"#20DCE9");box.addView(val);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int p,boolean user){val.setText(String.valueOf(p+min));}
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){if(action!=null)action.onValue(b.getProgress()+min);}
        });
        content.addView(box);
    }
    private Spinner spinner(String[] values) {
        Spinner sp=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,values);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);sp.setAdapter(a);return sp;
    }
    private static class SimpleSelectListener implements android.widget.AdapterView.OnItemSelectedListener {
        interface Action { void run(int pos); } final Action action;
        SimpleSelectListener(Action a){action=a;}
        public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){action.run(pos);}
        public void onNothingSelected(android.widget.AdapterView<?> p){}
    }

    private void setStatus(String text,String hex) {
        if(status!=null)status.setText("KONEKSI: "+text);
        if(status!=null)status.setTextColor(color(hex));
    }
    private void say(String text){if(message!=null)message.setText(text);}

    private void connectAuto() {
        say("Mencoba Wi-Fi terlebih dahulu...");
        io.execute(()->{
            try {
                JSONObject j=httpGet("/api/state");
                main.post(()->{state=j;setStatus("WI-FI TERHUBUNG","#25E6AE");say("ESP32 ditemukan melalui Wi-Fi.");refreshControls();});
            } catch(Exception e) {
                main.post(()->{say("Wi-Fi tidak tersedia. Mencari BLE...");startBleScan();});
            }
        });
    }
    private void connectWifi() {
        say("Memeriksa Wi-Fi MULTI AUDIO...");
        io.execute(()->{
            try {JSONObject j=httpGet("/api/state");main.post(()->{state=j;setStatus("WI-FI TERHUBUNG","#25E6AE");say("Wi-Fi aktif.");refreshControls();});}
            catch(Exception e){main.post(()->{setStatus("WI-FI TIDAK TERSEDIA","#FFB74D");say("Sambungkan HP ke hotspot MULTI AUDIO atau gunakan BLE.");});}
        });
    }

    private JSONObject httpGet(String path) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(BASE+path).openConnection();
        c.setConnectTimeout(2500);c.setReadTimeout(3000);c.setRequestMethod("GET");
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[1024];int n;while((n=in.read(b))>0)out.write(b,0,n);
            return new JSONObject(out.toString("UTF-8"));
        } finally {c.disconnect();}
    }
    private void sendSet(String key,String value) {
        String path="/api/set?k="+Uri.encode(key)+"&v="+Uri.encode(value);
        if("WI-FI TERHUBUNG".equals(statusText())) {
            io.execute(()->{try{httpGet(path);JSONObject j=httpGet("/api/state");main.post(()->{state=j;refreshControls();say("Perubahan diterapkan.");});}
                catch(Exception e){main.post(()->{setStatus("WI-FI TERPUTUS","#FFB74D");say("Wi-Fi gagal. Mencoba BLE...");startBleScan();});}});
        } else if(bleReady) {
            sendBle("SET|"+key+"|"+value);main.post(()->say("Perintah dikirim melalui BLE."));
            requestBleState();
        } else say("Belum ada koneksi.");
    }
    private String statusText(){String t=status==null?"":status.getText().toString();return t.startsWith("KONEKSI: ")?t.substring(9):t;}
    private void preset(String action) {
        if("WI-FI TERHUBUNG".equals(statusText())) {
            io.execute(()->{try{httpGet("/api/preset?a="+action+"&n="+selectedPreset);JSONObject j=httpGet("/api/state");main.post(()->{state=j;refreshControls();say("Preset "+action+" selesai.");});}catch(Exception e){main.post(()->say("Gagal menjalankan preset."));}});
        } else if(bleReady){sendBle("PRESET|"+action+"|"+selectedPreset);requestBleState();}
    }

    private void startBleScan() {
        if(bluetoothAdapter==null){setStatus("BLUETOOTH TIDAK DIDUKUNG","#FF6B6B");say("HP tidak menyediakan Bluetooth LE.");return;}
        if(Build.VERSION.SDK_INT>=31 && (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)!=PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT},71);return;
        }
        if(Build.VERSION.SDK_INT<=30 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION},72);return;
        }
        if(!bluetoothAdapter.isEnabled()){startActivity(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));return;}
        scanner=bluetoothAdapter.getBluetoothLeScanner();
        if(scanner==null){say("BLE scanner tidak tersedia.");return;}
        setStatus("MENCARI BLE","#FFB74D");say("Cari perangkat DLMS MINI...");
        ScanFilter filter=new ScanFilter.Builder().setServiceUuid(new android.os.ParcelUuid(SERVICE)).build();
        ScanSettings settings=new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        scanner.startScan(Collections.singletonList(filter),settings,scanCallback);
        main.postDelayed(()->{try{if(scanner!=null)scanner.stopScan(scanCallback);}catch(Exception ignored){}},12000);
    }
    private final ScanCallback scanCallback=new ScanCallback(){
        @Override public void onScanResult(int type,ScanResult result){
            BluetoothDevice d=result.getDevice();
            try {
                String n=d.getName();
                if(n==null || n.contains("DLMS")) {
                    scanner.stopScan(this);say("Menemukan "+(n==null?"DLMS MINI":n)+", menyambungkan...");
                    gatt=d.connectGatt(MainActivity.this,false,gattCallback,BluetoothDevice.TRANSPORT_LE);
                }
            } catch(SecurityException e){say("Izin Bluetooth belum diberikan.");}
        }
        @Override public void onScanFailed(int error){main.post(()->say("BLE scan gagal: "+error));}
    };
    private final BluetoothGattCallback gattCallback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int statusCode,int newState){
            if(newState==BluetoothProfile.STATE_CONNECTED){gatt=g;if(!g.requestMtu(185))g.discoverServices();}
            else if(newState==BluetoothProfile.STATE_DISCONNECTED){bleReady=false;g.close();main.post(()->{setStatus("BLE TERPUTUS","#FFB74D");say("Koneksi Bluetooth terputus.");});}
        }
        @Override public void onMtuChanged(BluetoothGatt g,int mtu,int statusCode){g.discoverServices();}
        @Override public void onServicesDiscovered(BluetoothGatt g,int statusCode){
            BluetoothGattService service=g.getService(SERVICE);
            if(service==null){main.post(()->say("Service BLE DLMS tidak ditemukan."));return;}
            rxChar=service.getCharacteristic(RX);txChar=service.getCharacteristic(TX);
            if(rxChar==null||txChar==null){main.post(()->say("Karakteristik BLE tidak lengkap."));return;}
            g.setCharacteristicNotification(txChar,true);
            BluetoothGattDescriptor d=txChar.getDescriptor(CCCD);
            if(d!=null){d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);g.writeDescriptor(d);}
            else {bleReady=true;main.post(()->{setStatus("BLUETOOTH BLE TERHUBUNG","#25E6AE");say("BLE siap.");requestBleState();});}
        }
        @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int statusCode){
            bleReady=true;main.post(()->{setStatus("BLUETOOTH BLE TERHUBUNG","#25E6AE");say("BLE siap.");requestBleState();});
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int statusCode){
            synchronized(writeQueue){writeBusy=false;flushBleQueue();}
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){handleBlePacket(c.getValue());}
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value){handleBlePacket(value);}
    };
    private void sendBle(String cmd) {
        if(!bleReady||rxChar==null||gatt==null)return;
        synchronized(writeQueue){writeQueue.add(cmd.getBytes(StandardCharsets.UTF_8));flushBleQueue();}
    }
    private void flushBleQueue(){
        if(writeBusy||writeQueue.isEmpty()||gatt==null||rxChar==null)return;
        byte[] data=writeQueue.poll();rxChar.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);rxChar.setValue(data);
        writeBusy=gatt.writeCharacteristic(rxChar);
    }
    private void requestBleState(){if(bleReady)sendBle("STATE");}
    private void handleBlePacket(byte[] data){
        if(data==null||data.length<2)return;
        if(data[0]==0x52){String msg=new String(data,1,data.length-1,StandardCharsets.UTF_8);main.post(()->say(msg));return;}
        if(data[0]!=0x53||data.length<5)return;
        int seq=((data[1]&255)<<8)|(data[2]&255),total=((data[3]&255)<<8)|(data[4]&255);
        if(total<=0||total>400||seq>=total)return;
        synchronized(this){
            if(stateChunks==null||stateTotal!=total){stateTotal=total;stateChunks=new byte[total][];}
            stateChunks[seq]=Arrays.copyOfRange(data,5,data.length);
            boolean done=true;for(byte[] p:stateChunks)if(p==null){done=false;break;}
            if(done){
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                for(byte[] p:stateChunks)try{out.write(p);}catch(Exception ignored){}
                byte[] json=out.toByteArray();stateChunks=null;stateTotal=0;
                try{JSONObject j=new JSONObject(new String(json,StandardCharsets.UTF_8));main.post(()->{state=j;refreshControls();});}
                catch(JSONException e){main.post(()->say("Data BLE tidak valid."));}
            }
        }
    }

    private void refreshControls() {
        if(state==null)return;
        setSeek("INPUT A GAIN",getIntArray("inputGain",0));
        setSeek("INPUT B GAIN",getIntArray("inputGain",1));
        setSeek("OUTPUT GAIN",getOutputParam(selectedOutput,5));
        setSeek("DELAY 0–300 ms",getIntArray("delay",selectedOutput));
        for(int b=0;b<10;b++){
            JSONArray a=getNested("eqGain",selectedEqChannel);
            setSeek("BAND "+(b+1)+" GAIN",(a==null?0:a.optInt(b,0))+12);
            JSONArray f=getNested("eqFreq",selectedEqChannel);
            setSeek("BAND "+(b+1)+" FREQUENCY",hzLogPosition(f==null?1000:f.optInt(b,1000)));
            JSONArray q=getNested("eqQ",selectedEqChannel);
            setSeek("BAND "+(b+1)+" Q FACTOR",(int)Math.round((q==null?1.0:q.optDouble(b,1.0))*100));
        }
        JSONArray cross=getNested("cross",selectedCrossOutput);
        if(cross!=null&&cross.length()>=8){
            setSeek("HPF FREQUENCY",hzLogPosition(cross.optInt(1,10)));
            setSeek("LPF FREQUENCY",hzLogPosition(cross.optInt(5,3000)));
            boolean hpfOn=cross.optInt(0,0)==1, lpfOn=cross.optInt(4,0)==1;
            setToggle("HPF_TOGGLE",hpfOn,"HPF");
            setToggle("LPF_TOGGLE",lpfOn,"LPF");
            setEnabled("HPF FREQUENCY",hpfOn);setEnabled("LPF FREQUENCY",lpfOn);
            setEnabled("HPF_SLOPE",hpfOn);setEnabled("HPF_TYPE",hpfOn);
            setEnabled("LPF_SLOPE",lpfOn);setEnabled("LPF_TYPE",lpfOn);
            setSpinner("HPF_SLOPE",cross.optInt(2,0));setSpinner("HPF_TYPE",cross.optInt(3,0));
            setSpinner("LPF_SLOPE",cross.optInt(6,0));setSpinner("LPF_TYPE",cross.optInt(7,0));
        }
        JSONArray effects=getNested("effects",selectedEffectChannel);
        if(effects!=null&&effects.length()>=2){
            JSONArray gate=effects.optJSONArray(0),limit=effects.optJSONArray(1);
            if(gate!=null){setSeek("GATE THRESHOLD (-60..0 dB)",gate.optInt(0,-60)+60);setSeek("GATE RANGE (-80..0 dB)",gate.optInt(1,-80)+80);}
            if(gate!=null){setSeek("GATE ATTACK (1..100)",gate.optInt(2,10));setSeek("GATE RELEASE (10..500)",gate.optInt(3,100));}
            if(limit!=null){setSeek("LIMITER THRESHOLD (-24..0 dB)",limit.optInt(0,-24)+24);setSeek("LIMITER RATIO (1..20)",limit.optInt(1,1)-1);setSeek("LIMITER ATTACK (1..100)",limit.optInt(2,10));setSeek("LIMITER RELEASE (10..500)",limit.optInt(3,100));}
        }
        for(int i=0;i<2;i++){
            setToggle("INPUT_MUTE_"+i,getIntArray("inputMute",i)==1,"INPUT "+(i==0?"A":"B")+" MUTE");
            setToggle("INPUT_INVERT_"+i,getIntArray("inputInvert",i)==1,"INPUT "+(i==0?"A":"B")+" INVERT");
        }
        for(int o=0;o<4;o++){
            setToggle("ROUTE_A_"+o,((getInt("routeA")>>o)&1)==1,"INPUT A");
            setToggle("ROUTE_B_"+o,((getInt("routeB")>>o)&1)==1,"INPUT B");
        }
        setToggle("OUTPUT_MUTE",getOutputParam(selectedOutput,6)==1,"OUTPUT MUTE");
        setToggle("OUTPUT_INVERT",getOutputParam(selectedOutput,7)==1,"OUTPUT INVERT");
        say("Parameter tersinkronisasi dengan DLMS MINI.");
    }
    private void setSeek(String key,int value){SeekBar b=seekBars.get(key);if(b!=null){int min=seekMins.containsKey(key)?seekMins.get(key):0;b.setProgress(Math.max(0,Math.min(b.getMax(),value-min)));}}
    private void setToggle(String key,boolean on,String title){Button b=toggleButtons.get(key);if(b!=null){b.setText(title+" "+(on?"ON":"OFF"));b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color(on?"#087F66":"#073B48")));}}
    private void setEnabled(String key,boolean enabled){SeekBar b=seekBars.get(key);if(b!=null)b.setEnabled(enabled);Spinner sp=namedSpinners.get(key);if(sp!=null)sp.setEnabled(enabled);}
    private void setSpinner(String key,int value){Spinner sp=namedSpinners.get(key);if(sp!=null&&value>=0&&value<sp.getCount()&&sp.getSelectedItemPosition()!=value)sp.setSelection(value);}
    private JSONArray getNested(String key,int index){JSONArray a=state==null?null:state.optJSONArray(key);return a==null?null:a.optJSONArray(index);}
    private int hzLogPosition(int hz){double min=Math.log(5),max=Math.log(20000);return (int)Math.max(0,Math.min(100,Math.round((Math.log(Math.max(5,hz))-min)*100.0/(max-min))));}
    private int getInt(String key){return state==null?0:state.optInt(key,0);}
    private int getIntArray(String key,int i){JSONArray a=state==null?null:state.optJSONArray(key);return a==null?0:a.optInt(i,0);}
    private int getOutputParam(int o,int p){JSONArray out=state==null?null:state.optJSONArray("output");JSONArray row=out==null?null:out.optJSONArray(o);return row==null?0:row.optInt(p,0);}
    private int[] getCross(){
        JSONArray a=state==null?null:state.optJSONArray("cross");JSONArray row=a==null?null:a.optJSONArray(selectedCrossOutput);
        int[] v=new int[8];if(row!=null)for(int i=0;i<Math.min(8,row.length());i++)v[i]=row.optInt(i,0);return v;
    }
    private int logHz(int p){double min=Math.log(5),max=Math.log(20000);return (int)Math.round(Math.exp(min+(max-min)*p/100.0));}
    private void toggleCross(int index){int[] v=getCross();if(index==0)v[0]=v[0]==0?1:0;else v[4]=v[4]==0?1:0;sendCross(v);}
    private void sendCross(int[] v){sendSet("cross",selectedCrossOutput+","+v[0]+","+v[1]+","+v[2]+","+v[3]+","+v[4]+","+v[5]+","+v[6]+","+v[7]);}

    @Override public void onRequestPermissionsResult(int req,String[] perms,int[] grants){
        super.onRequestPermissionsResult(req,perms,grants);
        if((req==71||req==72)&&grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)startBleScan();
    }
    @Override protected void onDestroy(){
        super.onDestroy();
        try{if(scanner!=null)scanner.stopScan(scanCallback);}catch(Exception ignored){}
        if(gatt!=null){gatt.disconnect();gatt.close();}
        io.shutdownNow();
    }
}
