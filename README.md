# Hotspot Relay

App តូចសម្រាប់ចែក V2Box តាម Hotspot។ វាស្តាប់លើ `0.0.0.0` (ច្រក 20808 SOCKS5 / 20809 HTTP)
ហើយបញ្ជូន traffic ទៅ V2Box ក្នុងម៉ាស៊ីន (`127.0.0.1:10808/10809`)។

1. V2Box → Connect (ទុកឲ្យដំណើរការ)
2. បើក Hotspot
3. Hotspot Relay → START (app បង្ហាញ IP)
4. ឧបករណ៍ម្ខាងទៀត៖ Wi-Fi → Proxy → Manual → Host = IP, Port = 20809 (HTTP) ឬ 20808 (SOCKS5)

Build៖ push ទៅ GitHub (branch main) → Actions → ទាញ `HotspotRelay.apk` ពី Artifacts។
