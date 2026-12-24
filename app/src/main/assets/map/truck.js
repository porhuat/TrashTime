// Draws the 3D trucks on the map. A truck looks the same size on the screen at every zoom.
const TRUCK_PIXELS = 74;

function makeTruck() {
  const paint = color => new THREE.MeshLambertMaterial({color}), glow = color => new THREE.MeshBasicMaterial({color});
  const yellow = paint(0xffc20e), dark = paint(0x2b2f33), glass = paint(0x4b6b7c), white = paint(0xffffff), green = paint(0x2f8f4e);
  const lamp = glow(0xff7a00), light = glow(0xfff3c4), group = new THREE.Group();
  const add = (geometry, material, x, y, z) => {
    const mesh = new THREE.Mesh(geometry, material);
    mesh.position.set(x, y, z);
    group.add(mesh);
    return mesh;
  };
  const box = (w, h, d, material, x, y, z) => add(new THREE.BoxGeometry(w, h, d), material, x, y, z);

  const shadow = new THREE.MeshBasicMaterial({color: 0x000000, transparent: true, opacity: .28, depthWrite: false});
  add(new THREE.PlaneGeometry(2.7, 6.6), shadow, .25, .03, .1).rotation.x = -Math.PI / 2;
  box(1.7, .25, 5.2, dark, 0, .55, 0);
  box(1.8, 1.55, 1.3, yellow, 0, 1.42, 2.05);
  box(1.6, .65, .06, glass, 0, 1.75, 2.71);
  box(1.84, .55, .7, glass, 0, 1.78, 2.15);
  box(1.7, .22, .1, white, 0, .8, 2.72);
  [-.6, .6].forEach(x => box(.3, .2, .06, light, x, 1.08, 2.72));
  box(1.95, 1.9, 3, yellow, 0, 1.65, -.25);
  box(2, .32, 3.02, green, 0, 1.3, -.25);
  const side = new THREE.Shape([[0, .6], [0, 2.75], [-.7, 2.6], [-1.35, 1.5], [-1.1, .6]].map(p => new THREE.Vector2(...p)));
  add(new THREE.ExtrudeGeometry(side, {depth: 1.95, bevelEnabled: false}), yellow, .975, 0, -1.75).rotation.y = -Math.PI / 2;
  box(1.6, .75, .08, dark, 0, 1.2, -3.02);
  box(.9, .2, .3, lamp, 0, 2.3, 2.1);
  for (const z of [2, -.9, -1.75]) for (const x of [-.85, .85]) {
    add(new THREE.CylinderGeometry(.44, .44, .34, 18), dark, x, .44, z).rotation.z = Math.PI / 2;
    add(new THREE.CylinderGeometry(.2, .2, .36, 12), white, x, .44, z).rotation.z = Math.PI / 2;
  }
  group.userData.lamp = lamp;
  return group;
}

// getTrucks returns [{lon, lat, turn}]. turn is the direction, 0 is south and it grows to the east.
function truckLayer(getTrucks) {
  const scene = new THREE.Scene(), camera = new THREE.Camera(), models = [];
  let renderer, map;
  scene.add(new THREE.HemisphereLight(0xffffff, 0xd8d2c0, 2));
  const sun = new THREE.DirectionalLight(0xfff1d6, 1.8);
  sun.position.set(-1, 2, 1);
  scene.add(sun);
  return {
    id: 'trucks', type: 'custom', renderingMode: '3d',
    onAdd(m, gl) {
      map = m;
      renderer = new THREE.WebGLRenderer({canvas: map.getCanvas(), context: gl, antialias: true});
      renderer.autoClear = false;
    },
    render(gl, matrix) {
      const trucks = getTrucks(), center = maplibregl.MercatorCoordinate.fromLngLat(map.getCenter());
      const meter = center.meterInMercatorCoordinateUnits();
      const size = TRUCK_PIXELS / 6 / (meter * 512 * Math.pow(2, map.getZoom()));
      while (models.length < trucks.length) { const t = makeTruck(); models.push(t); scene.add(t); }
      models.forEach((model, i) => {
        const truck = trucks[i];
        model.visible = !!truck;
        if (!truck) return;
        const at = maplibregl.MercatorCoordinate.fromLngLat([truck.lon, truck.lat]);
        model.position.set((at.x - center.x) / meter, 0, (at.y - center.y) / meter);
        model.rotation.y = truck.turn;
        model.scale.setScalar(size);
        model.userData.lamp.color.setHex(Math.floor(Date.now() / 350) % 2 ? 0xffa93d : 0xe85d00);
      });
      camera.projectionMatrix = new THREE.Matrix4().fromArray(matrix)
        .multiply(new THREE.Matrix4().makeTranslation(center.x, center.y, 0))
        .multiply(new THREE.Matrix4().makeScale(meter, -meter, meter))
        .multiply(new THREE.Matrix4().makeRotationX(Math.PI / 2));
      renderer.resetState();
      // Trucks are much larger than real ones, so houses must not cut into them.
      renderer.clearDepth();
      renderer.render(scene, camera);
      renderer.resetState();
    }
  };
}
